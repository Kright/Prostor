package me.kright.prostor.vulkan

import me.kright.gametools.util.closeOnFailure
import me.kright.prostor.vulkan.struct.GpuStruct
import org.lwjgl.vulkan.VK13.*

import java.lang.foreign.MemorySegment
import scala.jdk.CollectionConverters.*

/** Writes from any thread into buffers and images. They go to the GPU with the next submit of the queue's owner, before its lists. */
final class VulkanUploads private[vulkan](device: VulkanDevice, stagingBytes: Long, loadedBytes: Long) extends AutoCloseable {
  private val staging = new VulkanStaging(device, stagingBytes)
  /** begun with the first write, so what is closed after that waits for it */
  private var pending: VulkanCommandList | Null = null
  private val filling = new java.util.ArrayList[VulkanUploadWrite]()
  private val recent = new VulkanCopyTargets
  /** bytes that [[awaitRoom]] has let through for the next submit */
  private var admitted = 0L
  /** those of them whose writes have not ended: they may go with the submit after it */
  private var unended = 0L
  private var lastSubmitNs = System.nanoTime()

  /** For a loader, around each write of many bytes: frames go on beside it, and one that has to send all it has loaded at once is late. Waits until the
   * next submit has room for `bytes` among the [[VulkanNeeds.loadedBytes]] of one, and the staging too. A larger write goes alone.
   *
   * It waits for nobody on the thread of `queue.owner`, nor when there was no submit for 0.1 s: then no frame is there to be late.
   *
   * @param write of these bytes; it has its room in every submit until it ends */
  def awaitRoom[T](bytes: Long)(write: => T): T = if (Thread.currentThread() eq device.queue.owner) write else {
    synchronized {
      var leftNs = nsUntilStill
      while (leftNs > 0 && !hasRoom(bytes)) {
        wait(leftNs / 1_000_000 + 1)
        leftNs = nsUntilStill
      }
      admitted += bytes
      unended += bytes
    }
    try write finally synchronized(unended -= bytes)
  }

  inline def write[T](to: VulkanSlice[T])(inline element: Int => T): VulkanTicket = {
    fill(to)(write => GpuStruct.writeAll[T](to.count, write.segment, write.offset)(element))
  }

  /** @param index an `Int` without a sign for `UInt32` */
  inline def write(to: VulkanIndexSlice)(inline index: Int => Int): VulkanTicket = fill(to) { write =>
    val indexType = to.indexType
    var i = 0
    while (i < to.count) {
      indexType.write(index(i), write.segment, write.offset + i.toLong * indexType.bytes)
      i += 1
    }
  }

  /** @param fillBytes is given a segment of the length of `to`, with what was there before */
  def writeBytes(to: VulkanBufferPart)(fillBytes: MemorySegment => Unit): VulkanTicket = {
    fill(to)(write => fillBytes(write.part))
  }

  /** One mip of one layer.
   *
   * @param fillBytes is given a segment of [[VulkanImage.levelBytes]]: rows from the top, without gaps */
  inline def writeImage(to: VulkanImage, mip: Int = 0, layer: Int = 0)(inline fillBytes: MemorySegment => Unit): VulkanTicket = {
    fill(to, mip, layer)(write => fillBytes(write.part))
  }

  inline def fill(to: VulkanBufferPart)(inline body: VulkanUploadWrite => Unit): VulkanTicket = filled(begin(to))(body)

  /** [[writeImage]] for every frame: it makes no object of the segment */
  inline def fill(to: VulkanImage, mip: Int, layer: Int)(inline body: VulkanUploadWrite => Unit): VulkanTicket = filled(begin(to, mip, layer))(body)

  /** A rectangle of one mip of one layer, from `x`, `y`, counted from the top left; the other texels stay. For what is not compressed.
   *
   * @param body fills `width * height` texels: rows from the top, without gaps */
  inline def fillPart(to: VulkanImage, x: Int, y: Int, width: Int, height: Int, mip: Int = 0, layer: Int = 0)(inline body: VulkanUploadWrite => Unit): VulkanTicket =
    filled(beginPart(to, x, y, width, height, mip, layer))(body)

  /** commits a write once `body` has filled it; one that throws leaves nothing behind */
  inline def filled(write: VulkanUploadWrite)(inline body: VulkanUploadWrite => Unit): VulkanTicket = {
    try body(write) catch {
      case e: Throwable =>
        giveUp(write)
        throw e
    }
    commit(write)
  }

  def begin(to: VulkanBufferPart): VulkanUploadWrite = synchronized {
    val write = begin(to.buffer)(to.bytes)
    write.toBuffer = to
    write
  }

  def begin(to: VulkanImage, mip: Int, layer: Int): VulkanUploadWrite = {
    requirePlace(to, mip, layer)
    begin(to, 0, 0, to.info.widthAt(mip), to.info.heightAt(mip), mip, layer)
  }

  def beginPart(to: VulkanImage, x: Int, y: Int, width: Int, height: Int, mip: Int, layer: Int): VulkanUploadWrite = {
    requirePlace(to, mip, layer)
    inlineRequire(!to.info.format.isCompressed)(s"an upload into a part of ${to.label}, whose format ${to.info.format} is of blocks: only whole mips")
    inlineRequire(x >= 0 && y >= 0 && width > 0 && height > 0 && x <= to.info.widthAt(mip) - width && y <= to.info.heightAt(mip) - height) {
      s"an upload of ${width}x$height texels to $x, $y of mip $mip of ${to.label}, which is ${to.info.widthAt(mip)}x${to.info.heightAt(mip)} there"
    }
    begin(to, x, y, width, height, mip, layer)
  }

  private def requirePlace(to: VulkanImage, mip: Int, layer: Int): Unit = {
    inlineRequire(mip >= 0 && mip < to.info.mipLevels && layer >= 0 && layer < to.arrayLayers) {
      s"an upload into mip $mip of layer $layer of ${to.label}, ${to.shape}"
    }
    inlineRequire(to.info.samples == 1)(s"an upload into ${to.label}, which has ${to.info.samples} samples")
  }

  private def begin(to: VulkanImage, x: Int, y: Int, width: Int, height: Int, mip: Int, layer: Int): VulkanUploadWrite = synchronized {
    val write = begin(to)(to.info.format.byteSize(width, height))
    write.toImage = to
    write.mip = mip
    write.layer = layer
    write.x = x
    write.y = y
    write.width = width
    write.height = height
    write
  }

  private inline def begin(to: VulkanResource)(inline bytes: Long): VulkanUploadWrite = {
    // before the look at the resource: one that is closed after it waits for this write
    val now = device.lifetimes.now
    if (pending == null) pending = beginList(since = now)
    try {
      if (to.isClosed) throw new IllegalStateException(s"an upload into ${to.label}, which is closed")
      val write = staging.take(bytes)
      write.begunAt = now
      filling.add(write)
      write
    } finally dropEmptyPending()
  }

  def commit(write: VulkanUploadWrite): VulkanTicket = synchronized {
    endFilling(write)
    val list = pending.nn
    val image = write.toImage
    if (image == null) copyToBuffer(list, write, write.toBuffer.nn) else copyToImage(list, write, image)
    if (list.isObserved) list.record.used(VulkanRowUse.CopiesInto, if (image == null) write.toBuffer.nn.buffer else image.whole)
    list.record.copied(row = 0, write.bytes)
    val ticket = VulkanTicket(device.queue.timeline.last + 1)
    staging.give(write, after = ticket)
    ticket
  }

  /** a new image, whose layout is undefined, is brought to rest before the lists of the next submit */
  private[vulkan] def bringToRest(image: VulkanImage): Unit = synchronized {
    if (pending == null) pending = beginList(since = device.lifetimes.now)
    pending.nn.images.addNew(image)
  }

  def giveUp(write: VulkanUploadWrite): Unit = synchronized {
    endFilling(write)
    staging.give(write, after = VulkanTicket.done)
    dropEmptyPending()
  }

  /** nothing to submit; there may be writes in progress */
  def isEmpty: Boolean = synchronized {
    val list = pending
    list == null || (list.record.copiesOf(0) == 0 && list.images.isEmpty)
  }

  /** The copies and the new images so far, null for none. A value of the timeline is taken under the same lock, so the tickets given
   * before are of this submit and those given later of the next one. The list is to be finished. If it throws, nothing has changed.
   *
   * @param next the lists of the submit: what they leave in images comes after these uploads and before those that follow */
  private[vulkan] def take(next: java.util.ArrayList[VulkanCommandList]): VulkanCommandList | Null = synchronized {
    val list = if (isEmpty) null else pending
    if (list != null) {
      // what is still being written goes with the next list, which holds what these writes hold
      pending = if (filling.isEmpty) null else beginList(since = oldestFilling)
      list.barriers.memory(
        fromStage = VK_PIPELINE_STAGE_2_COPY_BIT,
        fromAccess = VK_ACCESS_2_TRANSFER_WRITE_BIT,
        toStage = VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT,
        toAccess = VK_ACCESS_2_MEMORY_READ_BIT | VK_ACCESS_2_MEMORY_WRITE_BIT)
      list.record.waited(list.barriers.takeCount())
      list.record.leave()
    }
    var i = 0
    while (i < next.size) {
      next.get(i).images.store()
      i += 1
    }
    device.queue.timeline.advance()
    admitted = unended
    lastSubmitNs = System.nanoTime()
    notifyAll()
    list
  }

  /** throws if somebody is still writing */
  override def close(): Unit = synchronized {
    val unfinished = filling.asScala.map(_.target.label).toSeq
    filling.forEach(staging.give(_, after = VulkanTicket.done))
    filling.clear()
    val list = pending
    if (list != null) list.close()
    pending = null
    staging.close()
    if (unfinished.nonEmpty) throw new IllegalStateException(s"$device is closed while uploads are being written: ${unfinished.mkString(", ")}")
  }

  private def endFilling(write: VulkanUploadWrite): Unit = {
    if (!filling.remove(write)) {
      device.lifetimes.requireOpen()
      throw new IllegalStateException("an upload is committed or given up once")
    }
  }

  private def copyToBuffer(list: VulkanCommandList, write: VulkanUploadWrite, to: VulkanBufferPart): Unit = {
    if (recent.add(to)) {
      list.barriers.memory(
        fromStage = VK_PIPELINE_STAGE_2_COPY_BIT,
        fromAccess = VK_ACCESS_2_TRANSFER_WRITE_BIT,
        toStage = VK_PIPELINE_STAGE_2_COPY_BIT,
        toAccess = VK_ACCESS_2_TRANSFER_WRITE_BIT)
      list.barriers.flush()
    }
    list.copies.buffer(write.from.nn, write.fromByte, to.raw, to.firstByte, write.bytes)
  }

  private def copyToImage(list: VulkanCommandList, write: VulkanUploadWrite, to: VulkanImage): Unit = {
    list.images.use(to, write.mip, 1, write.layer, 1, VulkanImageUse.CopyDestination)
    list.barriers.flush()
    list.copies.bufferToImage(write, to)
    // these copies go before whatever is submitted after this moment
    to.stored(to.part(write.mip, write.layer)) = true
  }

  private def beginList(since: Long): VulkanCommandList = {
    val list = device.queue.lists.take()
    list.begin("uploads", since)
    list.closeOnFailure(list.record.enter(VulkanRowKind.Uploads, "uploads"))
    // a list before may still read what the copies overwrite
    list.barriers.memory(
      fromStage = VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT,
      fromAccess = VK_ACCESS_2_MEMORY_WRITE_BIT,
      toStage = VK_PIPELINE_STAGE_2_COPY_BIT,
      toAccess = VK_ACCESS_2_TRANSFER_WRITE_BIT)
    list.barriers.flush()
    recent.clear()
    list
  }

  /** a list nobody writes into would hold all that is closed after it */
  private def dropEmptyPending(): Unit = {
    val list = pending
    if (list != null && filling.isEmpty && isEmpty) {
      pending = null
      list.close()
    }
  }

  private def hasRoom(bytes: Long): Boolean = {
    (admitted == 0 || admitted + bytes <= loadedBytes) && (bytes > stagingBytes || staging.hasRoom(bytes))
  }

  private def nsUntilStill: Long = lastSubmitNs + 100_000_000L - System.nanoTime()

  private def oldestFilling: Long = {
    var oldest = Long.MaxValue
    var i = 0
    while (i < filling.size) {
      oldest = Math.min(oldest, filling.get(i).begunAt)
      i += 1
    }
    oldest
  }
}
