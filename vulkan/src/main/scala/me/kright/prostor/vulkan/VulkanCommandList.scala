package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}
import org.lwjgl.vulkan.KHRSynchronization2.*
import org.lwjgl.vulkan.VK13.*
import org.lwjgl.vulkan.VkCommandBuffer

import java.lang.foreign.MemorySegment
import scala.collection.mutable.ArrayBuffer

/** Commands of one thread, from rest to rest: buffers are readable by all and images sampled before a list and after it, so lists know
 * nothing of each other. The queue uses the object again when the GPU is done with it: nobody keeps it after the submit. */
final class VulkanCommandList private[vulkan](val device: VulkanDevice) extends AutoCloseable {
  /** freed by the queue, [[close]] only gives the list up */
  private[vulkan] val natives = new CloseableScope
  private[vulkan] val lifespan = new VulkanLifespan
  private[vulkan] val commands = natives(new VulkanCommandBuffer(using device))
  private[vulkan] val barriers = natives.addOrCloseScope(new VulkanBarriers(commands.vk))
  private[vulkan] val images = new VulkanImageStates(barriers)
  private[vulkan] val buffers = new VulkanBufferStates(barriers)
  private[vulkan] val copies = natives.addOrCloseScope(new VulkanCopies(commands.vk))
  private[vulkan] val declared = new VulkanDeclared
  private[vulkan] val checks = new VulkanChecks(this)
  private val watchers = ArrayBuffer[VulkanListWatcher]()
  /** of these watchers those a submit asks */
  private[vulkan] val orders = ArrayBuffer[VulkanListOrder]()
  /** the images of windows that [[show]] has filled */
  private[vulkan] val shown = new java.util.ArrayList[VulkanWindowImage]()

  val record: VulkanRecord = new VulkanRecord(
    if (device.has(VulkanFeature.Timestamps)) natives.addOrCloseScope(new VulkanStamps(device, commands.vk)) else null)

  /** for commands of one's own */
  val vk: VkCommandBuffer = commands.vk

  /** behind [[write]] */
  val transients: VulkanTransients = natives(new VulkanTransients(this))
  private val computeCommands = new VulkanComputeCommands(this)
  private val rendering = natives.addOrCloseScope(new VulkanRendering(commands.vk))
  private val renderCommands = new VulkanRenderCommands(this, rendering)

  private var thread: Thread = Thread.currentThread()
  private var currentLabel = ""
  private var currentBracket: String | Null = null
  private var sentWith = VulkanTicket.done
  @volatile private var currentState = VulkanListState.Closed
  /** of the queue when the list was begun; null while it adds commands of its own */
  private var observer: VulkanListObserver | Null = null

  def label: String = currentLabel

  def state: VulkanListState = currentState

  /** the label of the bracket that is open; null between brackets */
  def bracket: String | Null = currentBracket

  /** of the last submit */
  def ticket: VulkanTicket = sentWith

  /** a named part, a row of [[record]] */
  inline def scope(label: String)(inline body: Unit): Unit = {
    enterScope(label)
    try body finally leaveScope()
  }

  def enterScope(label: String): Unit = {
    requireRecording()
    if (declared.pass != null) {
      throw new IllegalStateException(s"the list \"${this.label}\": the scope \"$label\" goes around the pass \"$currentBracket\", " +
        "for inside one of several layers a time takes a place for each of them")
    }
    record.enter(VulkanRowKind.Scope, label)
  }

  def leaveScope(): Unit = {
    requireRecording()
    if (!record.isInScope) throw new IllegalStateException(s"the list \"$label\" leaves a scope that is not open")
    val row = if (isObserved && currentBracket == null && record.isUsing) record.openRow else -1
    record.leave()
    if (row >= 0) tellObserver(row)
  }

  /** The next bracket reads a buffer that a bracket before it in this list has written. What uploads and copies have written, or lists
   * before this one, is read without a word. */
  def reads(buffer: VulkanBuffer[?]): this.type = {
    requireBetweenBrackets()
    requireOpen(buffer)
    declared.reads += buffer
    this
  }

  /** the next bracket writes into the buffer, and may read what it has written there */
  def writes(buffer: VulkanBuffer[?]): this.type = {
    requireBetweenBrackets()
    requireOpen(buffer)
    declared.writes += buffer
    this
  }

  /** the next bracket writes into these mips and layers, by `storage` of views of one mip and layer */
  def writes(view: VulkanImageView): this.type = {
    requireBetweenBrackets()
    requireOpen(view.image)
    inlineRequire(view.image.info.storage)(s"$view is written by a bracket and was made without `storage = true`")
    declared.images += view
    this
  }

  /** A bracket of dispatches, a row of [[record]]: they do not wait for each other, one that needs what another has written goes into the
   * next bracket. What was declared since the last bracket is for this one. */
  inline def compute(label: String)(inline body: VulkanComputeCommands => Unit): Unit = {
    val commands = beginCompute(label)
    try body(commands) finally endCompute()
  }

  def beginCompute(label: String): VulkanComputeCommands = {
    requireBetweenBrackets()
    takeDeclared(VulkanBufferUse.ComputeRead)
    enterBracket(VulkanRowKind.Compute, label)
    if (isObserved) recordDeclared()
    computeCommands.begin()
    computeCommands
  }

  def endCompute(): Unit = {
    requireRecording()
    computeCommands.end()
    leaveBracket()
  }

  /** A bracket of structures for rays, a row of [[record]]: they are built side by side, one that needs what another has built goes into the next
   * bracket. Compute and fragment shaders after it see them without a word; `reads` goes before it for what was written on the GPU. */
  inline def build(label: String, builder: VulkanStructureBuilder)(inline body: VulkanStructureBuilder => Unit): Unit = {
    beginBuild(label, builder)
    try body(builder) finally endBuild(builder)
  }

  def beginBuild(label: String, builder: VulkanStructureBuilder): Unit = {
    requireBetweenBrackets()
    requireOpen(builder)
    inlineRequire(declared.writes.isEmpty && declared.images.isEmpty)(s"`writes` before the bracket \"$label\", which builds structures and writes nothing else")
    // Rays of lists before go through what is built again. No test holds this barrier: without it the layer is silent and all rays are right, on both devices.
    barriers.memory(
      fromStage = VulkanCommandList.tracingStages,
      fromAccess = VK_ACCESS_2_NONE,
      toStage = VK_PIPELINE_STAGE_2_ACCELERATION_STRUCTURE_BUILD_BIT_KHR,
      toAccess = VK_ACCESS_2_ACCELERATION_STRUCTURE_READ_BIT_KHR | VK_ACCESS_2_ACCELERATION_STRUCTURE_WRITE_BIT_KHR)
    takeDeclared(VulkanBufferUse.BuildRead)
    enterBracket(VulkanRowKind.Build, label)
    if (isObserved) recordDeclared()
    builder.begin(this)
  }

  def endBuild(builder: VulkanStructureBuilder): Unit = {
    requireRecording()
    try builder.end() finally {
      barriers.memory(
        fromStage = VK_PIPELINE_STAGE_2_ACCELERATION_STRUCTURE_BUILD_BIT_KHR,
        fromAccess = VK_ACCESS_2_ACCELERATION_STRUCTURE_WRITE_BIT_KHR,
        toStage = VulkanCommandList.tracingStages,
        toAccess = VK_ACCESS_2_ACCELERATION_STRUCTURE_READ_BIT_KHR | VK_ACCESS_2_ACCELERATION_STRUCTURE_WRITE_BIT_KHR)
      leaveBracket()
    }
  }

  /** A pass, a row of [[record]]. What was declared since the last bracket is for this one; draws write into no buffers. */
  inline def render(pass: VulkanRenderPass)(inline body: VulkanRenderCommands => Unit): Unit = {
    render(pass, x = 0, y = 0, pass.width, pass.height)(body)
  }

  /** The same inside a rectangle in pixels from the top left: -1 to 1 of a shader is its width and height, and the images are not touched
   * outside of it, by clears neither. */
  inline def render(pass: VulkanRenderPass, x: Int, y: Int, width: Int, height: Int)(inline body: VulkanRenderCommands => Unit): Unit = {
    val commands = beginRender(pass, x, y, width, height)
    try body(commands) finally endRender()
  }

  def beginRender(pass: VulkanRenderPass, x: Int, y: Int, width: Int, height: Int): VulkanRenderCommands = {
    requireBetweenBrackets()
    requirePass(pass, x, y, width, height)
    rendering.take(images, pass, isWhole = width == pass.width && height == pass.height)
    takeDeclared(VulkanBufferUse.DrawRead)
    declared.pass = pass
    enterBracket(VulkanRowKind.Render, pass.label)
    if (isObserved) {
      recordAttachments(pass, isWhole = width == pass.width && height == pass.height)
      recordDeclared()
    }
    rendering.begin(pass, x, y, width, height)
    renderCommands.begin()
    renderCommands
  }

  def endRender(): Unit = {
    requireRecording()
    renderCommands.end()
    rendering.end()
    leaveBracket()
  }

  /** Memory of this list alone, good until it is done: constants of a pass, instances of a frame. Not for the next list. */
  inline def write[T](inline value: T)(using struct: GpuStruct[T]): GpuAddress[T] = {
    val address = takeTransient(struct, count = 1)
    GpuStruct.write[T](value, transients.segment, transients.offset)
    GpuAddress(address)
  }

  /** the same for `count` values one after another */
  inline def write[T](count: Int)(inline element: Int => T)(using struct: GpuStruct[T]): GpuAddress[T] = {
    val address = takeTransient(struct, count)
    GpuStruct.writeAll[T](count, transients.segment, transients.offset)(element)
    GpuAddress(address)
  }

  /** the step of [[write]], which is inline */
  def takeTransient(struct: GpuStruct[?], count: Int): Long = {
    requireRecording()
    transients.take(struct, count)
  }

  /** Tells `watcher` whether this list was submitted or given up. A list recorded after it that relies on what this one does is to be
   * given up with it: [[VulkanListOrder]] sees to that. */
  def watch(watcher: VulkanListWatcher): Unit = {
    requireRecording()
    watchers += watcher
  }

  /** a copy for the CPU, there once the list is done */
  def read(from: VulkanBufferPart, to: VulkanReadback): Unit = readBuffer(from.buffer, from.raw, from.firstByte, from.bytes, to, isWhole = true)

  /** The first `count` elements into the first bytes of a readback that may be longer; what is after them stays. Where lists need now more and now
   * less, one readback serves all. */
  def readFirst(from: VulkanBuffer[?], count: Int, to: VulkanReadback): Unit = {
    VulkanBufferPart.requireInside(from.label, first = 0, count, from.count)
    readBuffer(from, from.raw, fromByte = 0, count.toLong * from.elementBytes, to, isWhole = false)
  }

  private def readBuffer(from: VulkanResource, raw: VulkanRawBuffer, fromByte: Long, bytes: Long, to: VulkanReadback, isWhole: Boolean): Unit = {
    readInto(to, from, from, bytes, isWhole) {
      buffers.use(from, VulkanBufferUse.CopySource)
      barriers.flush()
      copies.buffer(raw, fromByte, to.raw, toByte = 0, bytes)
    }
  }

  /** the same of an image: mip after mip, in each layer after layer, rows from the top, no gaps */
  def read(from: VulkanImageView, to: VulkanReadback): Unit = {
    requireOneSample(from.image)
    inlineRequire(from.mipCount == 1 || from.image.info.format != VulkanFormat.D16) {
      s"${from.mipCount} mips of $from are read at once: Vulkan wants each of a depth at a multiple of 4 bytes, those of D16 are read one by one"
    }
    readInto(to, from.image, from, from.bytes, isWhole = true) {
      take(from, VulkanImageUse.CopySource)
      barriers.flush()
      copies.imageToBuffer(from, to.raw)
    }
  }

  /** as many bytes of another buffer, or of another part of this one */
  def copy(from: VulkanBufferPart, to: VulkanBufferPart): Unit = {
    requireBetweenBrackets()
    requireOpen(from.buffer)
    requireOpen(to.buffer)
    inlineRequire(from.bytes == to.bytes)(s"${from.bytes} bytes of ${from.buffer.label} are copied into ${to.bytes} of ${to.buffer.label}")
    inlineRequire((from.buffer ne to.buffer) || from.firstByte + from.bytes <= to.firstByte || to.firstByte + to.bytes <= from.firstByte) {
      s"${from.bytes} bytes of ${from.buffer.label} from ${from.firstByte} are copied to ${to.firstByte}, over themselves"
    }

    buffers.use(from.buffer, VulkanBufferUse.CopySource)
    buffers.use(to.buffer, VulkanBufferUse.CopyDestination)
    barriers.flush()
    recorded(VulkanRowKind.Copy, to.buffer.label, from.buffer, to.buffer, to.bytes)(copies.buffer(from.raw, from.firstByte, to.raw, to.firstByte, to.bytes))
  }

  /** Elements the CPU has now, into the place of `first` and those after it. This list and those after it find them there from here on, and
   * lists before it do not, which an upload cannot promise. `from` is free at once. */
  def copy(from: MemorySegment, to: VulkanBuffer[?], first: Int): Unit = {
    val bytes = from.byteSize
    requireWhole(bytes, to, first)
    val taken = transients.take(GpuStruct[Int], Math.toIntExact(bytes / 4))
    MemorySegment.copy(from, 0L, transients.segment, transients.offset, bytes)
    copyTaken(taken, to, first)
  }

  /** The same into a buffer of indices, which may hold other things too.
   *
   * @param firstByte a multiple of 4, as the bytes of `from` are */
  def copyBytes(from: MemorySegment, to: VulkanIndexBuffer, firstByte: Long): Unit = {
    val bytes = from.byteSize
    requireBetweenBrackets()
    requireOpen(to)
    inlineRequire(bytes > 0 && bytes % 4 == 0 && firstByte >= 0 && firstByte % 4 == 0 && firstByte + bytes <= to.raw.bytes) {
      s"$bytes bytes are copied to byte $firstByte of ${to.label}, which has ${to.raw.bytes}: whole words within it are copied"
    }
    transients.take(GpuStruct[Int], Math.toIntExact(bytes / 4))
    MemorySegment.copy(from, 0L, transients.segment, transients.offset, bytes)
    copyTransients(to, to.raw, firstByte, bytes)
  }

  /** The same for what was written into the memory of this list: elements that are made for this need no memory of their own.
   *
   * @param taken what the last [[takeTransient]] has returned, or `bits` of the last [[write]] */
  def copyTaken(taken: Long, to: VulkanBuffer[?], first: Int): Unit = {
    requireRecording()
    inlineRequire(transients.isLast(taken))(s"the list \"$label\" copies into ${to.label} what was not taken last: a `write` or a copy of memory came between, or it is of another list")
    val bytes = transients.takenBytes
    requireWhole(bytes, to, first)
    copyTransients(to, to.raw, first.toLong * to.elementBytes, bytes)
  }

  private def copyTransients(to: VulkanResource, raw: VulkanRawBuffer, firstByte: Long, bytes: Long): Unit = {
    buffers.use(to, VulkanBufferUse.CopyDestination)
    barriers.flush()
    recorded(VulkanRowKind.Copy, to.label, from = null, to, bytes)(copies.buffer(transients.buffer, transients.offset, raw, firstByte, bytes))
  }

  private def requireWhole(bytes: Long, to: VulkanBuffer[?], first: Int): Unit = {
    requireBetweenBrackets()
    requireOpen(to)
    inlineRequire(bytes > 0 && bytes % to.elementBytes == 0 && first >= 0 && first.toLong * to.elementBytes + bytes <= to.raw.bytes) {
      s"$bytes bytes are copied to element $first of ${to.label}, which has ${to.count} of ${to.elementBytes} bytes"
    }
  }

  /** the same mips and layers of another image, of the same size and as many bytes a texel */
  def copy(from: VulkanImageView, to: VulkanImageView): Unit = {
    inlineRequire(from.width == to.width && from.height == to.height && from.mipCount == to.mipCount && from.layerCount == to.layerCount &&
      from.image.info.samples == to.image.info.samples && from.image.info.format.hasTexelsOf(to.image.info.format)) {
      s"$from of ${from.image.shape} is copied into $to of ${to.image.shape}, their sizes, samples or texels differ"
    }

    between(from, to, to.image.label)(copies.image(from, to))
  }

  /** Rectangles of one mip into another image or into other places of the same one, by one command; all around them stays. What
   * is written overlaps neither what is read nor what is written by another one: of the second the validation layer is silent. */
  def copy(from: VulkanImageView, to: VulkanImageView, rectangles: VulkanCopyRectangles): Unit = {
    requireBetweenBrackets()
    requireOpen(from.image)
    requireOpen(to.image)
    requireRectangles(from, to, rectangles)
    if (rectangles.size == 0) return

    val isWithin = from.overlaps(to)
    val fromUse = if (isWithin) VulkanImageUse.CopyWithin else VulkanImageUse.CopySource
    val toUse = if (isWithin) VulkanImageUse.CopyWithin else VulkanImageUse.CopyDestination
    take(from, fromUse)
    if (!isWithin) take(to, toUse)
    barriers.flush()
    val bytes = rectangles.texels * to.image.info.format.blockBytes * to.layerCount * to.image.info.samples
    recorded(VulkanRowKind.Copy, to.image.label, from, to, bytes)(copies.rectangles(from, to, rectangles, fromUse, toUse))
  }

  /** A scaled copy of one mip, which also turns one format into another.
   *
   * @param linear the mean of neighbours, false for the nearest texel */
  def blit(from: VulkanImageView, to: VulkanImageView, linear: Boolean = true): Unit = blitAs(to.image.label, from, to, linear)

  /** A picture into the image that `acquire` of the window has got, scaled to all of it; nothing where it has got none. The submit of the
   * list shows it. By the owner of the queue, once a window and a submit.
   *
   * @param from one mip of one layer; what it holds is encoded for `signal` of the window already, nothing converts it */
  def show(from: VulkanImageView, in: VulkanWindowSurface, linear: Boolean = true): Unit = {
    requireBetweenBrackets()
    device.queue.requireOwner()
    requireOpen(in)
    inlineRequire(from.image.info.format != VulkanFormat.Rgba8Srgb) {
      s"$from is Rgba8Srgb, a copy of it in ${in.label} would be decoded and darker: make it Rgba8 with Rgba8Srgb among its viewFormats"
    }
    val into = in.held
    if (into == null) return
    val signal = into.swapchain.signal
    inlineRequire(!signal.isHdr || from.image.info.format == signal.format) {
      s"${in.label} takes $signal, which is drawn into ${signal.format}, and $from is ${from.image.info.format}: look at `signal` of the window after `acquire`"
    }
    inlineRequire(!shown.contains(into))(s"the list \"$label\" shows in ${in.label} twice")

    val target = into.image.whole
    // all of it is written: what the window had there is dropped
    if (!images.has(target.image)) images.addNew(target.image)
    blitAs(in.label, from, target, linear)
    shown.add(into)
  }

  /** Zeros into `count` elements from `first`, in the order of the list as a copy is. */
  def clear(buffer: VulkanBuffer[?], first: Int, count: Int): Unit = {
    requireBetweenBrackets()
    requireOpen(buffer)
    inlineRequire(first >= 0 && count > 0 && first <= buffer.count - count)(s"$count elements from $first of ${buffer.label} are cleared, which has ${buffer.count}")
    buffers.use(buffer, VulkanBufferUse.Clear)
    barriers.flush()
    val bytes = count.toLong * buffer.elementBytes
    recorded(VulkanRowKind.Copy, buffer.label, from = null, buffer, bytes)(copies.zeros(buffer.raw, first.toLong * buffer.elementBytes, bytes))
  }

  /** Before a bracket writes commands for [[VulkanRenderCommands.drawIndirect]]: the counts are 0 then, and on a device that draws without
   * them the commands are empty too. */
  def clearDraws(draws: VulkanSlice[DrawIndexed], counts: VulkanSlice[Int]): Unit =
    clearDraws(draws.buffer, draws.first, draws.count, counts.buffer, counts.first, counts.count)

  /** The same for every frame: a slice that a method takes may be an allocation. */
  def clearDraws(draws: VulkanBuffer[DrawIndexed], firstDraw: Int, drawCount: Int, counts: VulkanBuffer[Int], firstCount: Int, countCount: Int): Unit = {
    VulkanBufferPart.requireInside(draws.label, firstDraw, drawCount, draws.count)
    VulkanBufferPart.requireInside(counts.label, firstCount, countCount, counts.count)
    requireBetweenBrackets()
    requireOpen(draws)
    requireOpen(counts)
    val isCounted = device.indirectDraws.isCounted(draws)
    val drawBytes = drawCount.toLong * draws.elementBytes
    val countBytes = countCount.toLong * counts.elementBytes

    // on every device, so the same declarations are right after it
    buffers.use(draws, VulkanBufferUse.Clear)
    buffers.use(counts, VulkanBufferUse.Clear)
    barriers.flush()
    recorded(VulkanRowKind.Copy, draws.label, from = null, counts, if (isCounted) countBytes else drawBytes + countBytes) {
      if (!isCounted) {
        copies.zeros(draws.raw, firstDraw.toLong * draws.elementBytes, drawBytes)
        if (isObserved) record.used(VulkanRowUse.CopiesInto, draws)
      }
      copies.zeros(counts.raw, firstCount.toLong * counts.elementBytes, countBytes)
    }
  }

  /** Before commands of one's own in [[vk]]: brings the view into the layout of `use` and waits for the uses before. The end of the list
   * brings it to rest. Those commands are a row of [[record]] when a [[scope]] goes around them and this call. */
  def use(view: VulkanImageView, use: VulkanImageUse): Unit = {
    requireBetweenBrackets()
    requireOpen(view.image)
    take(view, use)
    barriers.flush()
    if (isObserved) record.used(VulkanCommandList.rowUseOf(use), view)
  }

  /** The same for a buffer, all of it: waits for what this list has done with it before. A bracket after [[VulkanBufferUse.ComputeWrite]] that reads it says so by [[reads]];
   * what was copied or cleared is there for every bracket. */
  def use(buffer: VulkanBuffer[?], use: VulkanBufferUse): Unit = {
    requireBetweenBrackets()
    requireOpen(buffer)
    buffers.use(buffer, use)
    barriers.flush()
    if (isObserved) record.used(VulkanCommandList.rowUseOf(use), buffer)
  }

  /** Whether something is there for who samples it, copies it or continues it by a pass: by this list so far, else by the lists submitted
   * before. What a list recorded meanwhile will leave there is not known here. */
  def holds(image: VulkanImage, mip: Int = 0, layer: Int = 0): Boolean = {
    requireRecording()
    images.holds(image, image.part(mip, layer))
  }

  /** gives up a list that is not submitted, with all that was recorded; nothing after the submit */
  override def close(): Unit = synchronized {
    if (state == VulkanListState.Recording || state == VulkanListState.Recorded) {
      val failure = tell(_.givenUp(this))
      release()
      if (failure != null) throw failure
    }
  }

  private[vulkan] def begin(label: String, since: Long): Unit = {
    device.lifetimes.begin(lifespan, label, since)
    try commands.begin(label) catch {
      case e: Throwable =>
        release()
        throw e
    }
    record.clear()
    observer = device.queue.observer
    thread = Thread.currentThread()
    currentLabel = label
    currentState = VulkanListState.Recording
  }

  def end(): Unit = {
    requireBetweenBrackets()
    if (!declared.isEmpty) throw new IllegalStateException(s"the list \"$label\" ends, and the bracket its last `reads` and `writes` are for never came")
    finish()
  }

  /** [[end]] for a list many threads have written under a lock */
  private[vulkan] def finish(): Unit = {
    images.rest()
    buffers.rest()
    barriers.flush()
    commands.end()
    currentState = VulkanListState.Recorded
  }

  private[vulkan] def requireRecorded(): Unit = {
    if (state != VulkanListState.Recorded) throw new IllegalStateException(s"the list \"$label\" is $state, a list is submitted once, after it is recorded")
  }

  /** @param submit the lists of one submit, this one is at `index` */
  private[vulkan] def requireOrder(submit: java.util.ArrayList[VulkanCommandList], index: Int): Unit = {
    var i = 0
    while (i < orders.length) {
      orders(i).requireKept(this, submit, index)
      i += 1
    }
  }

  private[vulkan] def sent(ticket: VulkanTicket): Unit = {
    sentWith = ticket
    currentState = VulkanListState.Submitted
  }

  /** @return what watchers have thrown, null for nothing */
  private[vulkan] def tellSubmitted(): Throwable | Null = tell(_.submitted(this))

  /** the GPU is done with it, or it was never submitted, or has not begun */
  private[vulkan] def release(): Unit = {
    watchers.clear()
    orders.clear()
    shown.clear()
    images.clear()
    buffers.clear()
    barriers.clear()
    transients.clear()
    if (currentBracket != null) endBracket()
    declared.clear()
    device.lifetimes.end(lifespan)
    currentState = VulkanListState.Closed
    device.queue.lists.give(this)
  }

  private inline def tell(inline word: VulkanListWatcher => Unit): Throwable | Null = {
    var failure: Throwable | Null = null
    var i = 0
    while (i < watchers.length) {
      try word(watchers(i)) catch {
        case e: Throwable => failure = joined(failure, e)
      }
      i += 1
    }
    failure
  }

  private inline def readInto(to: VulkanReadback, from: VulkanResource, part: VulkanImageView | VulkanResource, bytes: Long, isWhole: Boolean)(inline copy: Unit): Unit = {
    requireBetweenBrackets()
    requireOpen(from)
    requireOpen(to)
    inlineRequire(bytes == to.bytes || !isWhole && bytes < to.bytes)(s"$bytes bytes of ${from.label} are read into ${to.label} of ${to.bytes}")
    to.order(this)
    watchers += to

    recorded(VulkanRowKind.Read, to.label, part, to, bytes)(copy)
    // nothing in this list looks at it, so it goes with the next barriers
    barriers.memory(
      fromStage = VK_PIPELINE_STAGE_2_COPY_BIT,
      fromAccess = VK_ACCESS_2_TRANSFER_WRITE_BIT,
      toStage = VK_PIPELINE_STAGE_2_HOST_BIT | VK_PIPELINE_STAGE_2_COPY_BIT,
      toAccess = VK_ACCESS_2_HOST_READ_BIT | VK_ACCESS_2_TRANSFER_WRITE_BIT)
  }

  private def blitAs(label: String, from: VulkanImageView, to: VulkanImageView, linear: Boolean): Unit = {
    requireOneSample(from.image)
    requireOneSample(to.image)
    inlineRequire(from.mipCount == 1 && to.mipCount == 1 && from.layerCount == to.layerCount) {
      s"a blit is of one mip and of as many layers: $from into $to"
    }
    requireBlits(from.image, to.image, linear)

    between(from, to, label)(copies.blit(from, to, linear))
  }

  private inline def between(from: VulkanImageView, to: VulkanImageView, label: String)(inline copy: Unit): Unit = {
    requireBetweenBrackets()
    requireOpen(from.image)
    requireOpen(to.image)
    inlineRequire(!from.overlaps(to))(s"$from is copied into $to, a part of itself")

    take(from, VulkanImageUse.CopySource)
    take(to, VulkanImageUse.CopyDestination)
    barriers.flush()
    recorded(VulkanRowKind.Copy, label, from, to, to.bytes)(copy)
  }

  /** The barriers before a bracket: for what it has declared, and to rest for all else, which it may read without a word.
   *
   * @param read what the buffers of [[reads]] are for in it */
  private def takeDeclared(read: VulkanBufferUse): Unit = {
    var i = 0
    while (i < declared.images.length) {
      images.take(declared.images(i), VulkanImageUse.Storage)
      i += 1
    }
    images.rest()
    i = 0
    while (i < declared.reads.length) {
      buffers.use(declared.reads(i), read)
      i += 1
    }
    i = 0
    while (i < declared.writes.length) {
      buffers.use(declared.writes(i), VulkanBufferUse.ComputeWrite)
      i += 1
    }
    buffers.restCopied()
    barriers.flush()
  }

  private def enterBracket(kind: VulkanRowKind, label: String): Unit = {
    currentBracket = label
    record.enter(kind, label)
    record.waited(barriers.takeCount())
  }

  private def leaveBracket(): Unit = {
    val row = if (isObserved) record.bracketRow else -1
    record.leaveBracket()
    endBracket()
    if (row >= 0) tellObserver(row)
  }

  private def endBracket(): Unit = {
    images.endPass()
    declared.clear()
    currentBracket = null
  }

  /** A row of [[record]] for one copy.
   *
   * @param from null for zeros */
  private inline def recorded(kind: VulkanRowKind, label: String, from: VulkanImageView | VulkanResource | Null, to: VulkanImageView | VulkanResource,
                              bytes: Long)(inline copy: Unit): Unit = {
    record.enter(kind, label)
    copy
    val row = record.rowCount - 1
    record.copied(row, bytes)
    record.waited(barriers.takeCount())
    if (isObserved) {
      if (from != null) record.used(VulkanRowUse.CopiesFrom, from)
      record.used(VulkanRowUse.CopiesInto, to)
    }
    record.leave()
    if (isObserved) tellObserver(row)
  }

  private[vulkan] def isObserved: Boolean = observer != null

  private def tellObserver(row: Int): Unit = {
    val told = observer
    if (told == null) return
    // what it adds is not told to it
    observer = null
    try told.rowRecorded(this, row) finally observer = told
  }

  private def recordDeclared(): Unit = {
    declared.reads.foreach(record.used(VulkanRowUse.Reads, _))
    declared.writes.foreach(record.used(VulkanRowUse.Writes, _))
    declared.images.foreach(record.used(VulkanRowUse.Writes, _))
  }

  private def recordAttachments(pass: VulkanRenderPass, isWhole: Boolean): Unit = {
    val depth = pass.depth
    pass.colors.foreach(recordAttachment(_, isWhole))
    if (depth != null) recordAttachment(depth, isWhole)
  }

  private def recordAttachment(attachment: VulkanAttachment, isWhole: Boolean): Unit = {
    record.used(if (attachment.load == VulkanLoad.Keep || !isWhole) VulkanRowUse.Continues else VulkanRowUse.Draws, attachment.view)
    val resolve = attachment.resolve
    if (resolve != null) record.used(VulkanRowUse.Resolves, resolve.to)
  }

  private def take(view: VulkanImageView, use: VulkanImageUse): Unit = {
    images.use(view.image, view.firstMip, view.mipCount, view.firstLayer, view.layerCount, use)
  }

  private def requirePass(pass: VulkanRenderPass, x: Int, y: Int, width: Int, height: Int): Unit = {
    inlineRequire(width > 0 && height > 0 && x >= 0 && y >= 0 && x.toLong + width <= pass.width && y.toLong + height <= pass.height) {
      s"the pass \"${pass.label}\" is ${pass.width}x${pass.height}, and the rectangle ${width}x$height at ($x, $y) is not inside it or is empty"
    }
    inlineRequire(declared.writes.isEmpty && declared.images.isEmpty) {
      s"`writes` before the pass \"${pass.label}\": buffers and storage images are written by compute, what a pass draws into is in its attachments"
    }
    var i = 0
    while (i < pass.views.length) {
      requireOpen(pass.views(i).image)
      i += 1
    }
  }

  private def requireRectangles(from: VulkanImageView, to: VulkanImageView, rectangles: VulkanCopyRectangles): Unit = {
    inlineRequire(from.mipCount == 1 && to.mipCount == 1 && from.layerCount == to.layerCount && from.image.info.samples == to.image.info.samples &&
      from.image.info.format.hasTexelsOf(to.image.info.format) && !from.image.info.format.isCompressed) {
      s"rectangles of $from of ${from.image.shape} are copied into $to of ${to.image.shape}: they are of one mip, of as many layers and samples, " +
        "of equal texels and not of compressed ones"
    }
    inlineRequire((from.image ne to.image) || !from.overlaps(to) || (from.firstLayer == to.firstLayer && from.layerCount == to.layerCount)) {
      s"rectangles of $from are copied into $to, which has some of its layers and not all"
    }
    var i = 0
    while (i < rectangles.size) {
      inlineRequire(isInside(from, rectangles.fromX(i), rectangles.fromY(i), rectangles.width(i), rectangles.height(i)) &&
        isInside(to, rectangles.toX(i), rectangles.toY(i), rectangles.width(i), rectangles.height(i))) {
        s"the rectangle $i, ${rectangles.width(i)}x${rectangles.height(i)} at (${rectangles.fromX(i)}, ${rectangles.fromY(i)}) of $from " +
          s"into (${rectangles.toX(i)}, ${rectangles.toY(i)}) of $to, is empty or not inside them"
      }
      i += 1
    }
  }

  private def isInside(view: VulkanImageView, x: Int, y: Int, width: Int, height: Int): Boolean =
    width > 0 && height > 0 && x >= 0 && y >= 0 && x <= view.width - width && y <= view.height - height

  private def requireOneSample(image: VulkanImage): Unit = {
    inlineRequire(image.info.samples == 1)(s"${image.label} has ${image.info.samples} samples: they are resolved before a blit or a copy for the CPU")
  }

  private def requireBlits(from: VulkanImage, to: VulkanImage, linear: Boolean): Unit = {
    inlineRequire(from.info.format.depth == to.info.format.depth && !(linear && from.info.format.depth)) {
      s"a blit of ${from.label} into ${to.label}: depth goes into depth only, and with linear = false"
    }
    requireFeature(from, VK_FORMAT_FEATURE_2_BLIT_SRC_BIT, "blits from")
    requireFeature(to, VK_FORMAT_FEATURE_2_BLIT_DST_BIT, "blits into")
    if (linear) requireFeature(from, VK_FORMAT_FEATURE_2_SAMPLED_IMAGE_FILTER_LINEAR_BIT, "linear blits from")
  }

  /** @param bit `VK_FORMAT_FEATURE_2_…` */
  private def requireFeature(image: VulkanImage, bit: Long, what: String): Unit = {
    if ((image.features & bit) == 0) throw new VulkanException(s"${image.label}: $device has no $what images of ${image.info.format}")
  }

  private[vulkan] def requireBetweenBrackets(): Unit = {
    requireRecording()
    if (currentBracket != null) {
      throw new IllegalStateException(s"the list \"$label\": inside the bracket \"$currentBracket\" only its own commands are recorded, all else goes before it or after it")
    }
  }

  private def requireRecording(): Unit = {
    if (state != VulkanListState.Recording) throw new IllegalStateException(s"the list \"$label\" is $state, nothing more is recorded into it")
    val caller = Thread.currentThread()
    if (caller ne thread) throw new IllegalStateException(s"the list \"$label\" is recorded by $thread and is called from $caller")
  }

  private[vulkan] def requireOpen(resource: VulkanResource): Unit = {
    if (resource.isClosed) throw new IllegalStateException(s"the list \"$label\" uses ${resource.label}, which is closed")
  }
}


private object VulkanCommandList {
  /** where rays are traced, and where what they go through is built */
  private inline val tracingStages = VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT | VK_PIPELINE_STAGE_2_FRAGMENT_SHADER_BIT | VK_PIPELINE_STAGE_2_ACCELERATION_STRUCTURE_BUILD_BIT_KHR

  private def rowUseOf(use: VulkanImageUse): VulkanRowUse = use match {
    case VulkanImageUse.ColorTarget | VulkanImageUse.DepthTarget | VulkanImageUse.CopyWithin => VulkanRowUse.Continues
    case VulkanImageUse.Storage => VulkanRowUse.Writes
    case VulkanImageUse.CopySource => VulkanRowUse.CopiesFrom
    case VulkanImageUse.CopyDestination => VulkanRowUse.CopiesInto
    case _ => VulkanRowUse.Samples
  }

  private def rowUseOf(use: VulkanBufferUse): VulkanRowUse = use match {
    case VulkanBufferUse.ComputeRead | VulkanBufferUse.DrawRead | VulkanBufferUse.BuildRead => VulkanRowUse.Reads
    case VulkanBufferUse.ComputeWrite => VulkanRowUse.Writes
    case VulkanBufferUse.CopySource => VulkanRowUse.CopiesFrom
    case VulkanBufferUse.CopyDestination | VulkanBufferUse.Clear => VulkanRowUse.CopiesInto
  }
}
