package me.kright.prostor.scene.gpu

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.computeProgram
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuOutput, GpuStruct}

import java.lang.foreign.MemorySegment
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Changes of records that lists read: `changes(slot) = record`, the last one of a slot holds. The next [[RecordChanges.scatter]] puts
 * them into their places on the GPU. One thread at a time, but for lists, which any thread submits or gives up. */
final class RecordChanges[T](val records: GrowingBuffer[VulkanBuffer[T]], compiler: ShaderCompiler)
                            (using struct: GpuStruct[T], push: GpuStruct[RecordChangesPush[T]], device: VulkanDevice)
  extends VulkanListWatcher, AutoCloseable {
  private val program = compiler.computeProgram(s"${records.label}/changes", RecordChanges.shader(push))

  /** under the lock */
  private val batches = ArrayBuffer[RecordBatch[T]]()
  private var filled = 0
  /** what the next list takes */
  private var open = openBatch()
  /** By slot: where its last change is, the number of the batch in the high half and the place there in the low one. So of the changes a
   * list gives back only those are taken that nothing came after. */
  private var places = new Array[Long](records.count)

  // for [[dispatch]]
  private var slotsOfList = GpuAddress[Int](0)
  private var recordsOfList = GpuAddress[T](0)
  private var toOfList = GpuOutput[T](0)
  private var countOfList = 0

  /** the changes no list has */
  def size: Int = {
    takeBack()
    open.count
  }

  /** `record` is made in this call, or it is allocated */
  inline def update(slot: Int, inline record: T): Unit = {
    val place = placeFor(slot)
    GpuStruct.write[T](record, recordMemory, place.toLong * GpuStruct.sizeOf[T])
    keep(slot, place)
  }

  /** no [[update]] of a slot below `count` makes room */
  def reserve(count: Int): Unit = if (count > places.length) places = java.util.Arrays.copyOf(places, count).nn

  /** The slot is not in use any more and what it holds next does not come through here: no list to come changes it. */
  def forget(slot: Int): Unit = {
    if (slot < places.length) {
      val place = places(slot)
      places(slot) = 0L
      if (RecordChanges.batchOf(place) == open.number) {
        open.remove(place.toInt)
        if (place.toInt < open.count) places(open.slots(place.toInt)) = place
      }
    }
  }

  /** the steps of [[update]], which is inline */
  def recordMemory: MemorySegment = open.records.segment

  def placeFor(slot: Int): Int = {
    if (slot < 0) throw new IllegalArgumentException(s"${records.label}: a change of the record $slot")
    if (slot >= places.length) places = java.util.Arrays.copyOf(places, Math.max(slot + 1, places.length * 2)).nn
    val place = places(slot)
    if (RecordChanges.batchOf(place) == open.number) place.toInt
    else {
      open.reserveOne()
      open.count
    }
  }

  def keep(slot: Int, place: Int): Unit = {
    if (place == open.count) {
      open.slots(place) = slot
      open.count += 1
      places(slot) = RecordChanges.placeOf(open.number, place)
    }
  }

  override def submitted(list: VulkanCommandList): Unit = decide(list, isGivenUp = false)

  override def givenUp(list: VulkanCommandList): Unit = decide(list, isGivenUp = true)

  override def close(): Unit = synchronized {
    program.close()
  }

  /** hands the changes to `list`, which declares that it writes the records */
  private def give(list: VulkanCommandList): Boolean = {
    takeBack()
    val to = records.complete(list)
    toOfList = to.output
    countOfList = open.count
    if (countOfList > 0) {
      slotsOfList = GpuAddress(copyInto(list, GpuStruct[Int], open.slots.segment))
      recordsOfList = GpuAddress(copyInto(list, struct, open.records.segment))
      synchronized(open.givenTo = list)
      list.watch(this)
      list.writes(to)
      open = openBatch()
    }
    countOfList > 0
  }

  private def dispatch(compute: VulkanComputeCommands): Unit = {
    if (countOfList > 0) compute.bind(program)
    var first = 0
    while (first < countOfList) {
      val count = Math.min(countOfList - first, RecordChanges.mostInDispatch)
      compute.push(RecordChangesPush[T](
        slots = GpuAddress(slotsOfList.bits + first * 4L),
        records = GpuAddress(recordsOfList.bits + first.toLong * struct.kind.size),
        to = toOfList,
        count = count))
      compute.dispatch(Math.ceilDiv(count, RecordChanges.groupSize), 1, 1)
      first += count
    }
  }

  /** @return the address of as many elements as are changed */
  private def copyInto(list: VulkanCommandList, of: GpuStruct[?], from: MemorySegment): Long = {
    val address = list.takeTransient(of, countOfList)
    MemorySegment.copy(from, 0L, list.transients.segment, list.transients.offset, countOfList.toLong * of.kind.size)
    address
  }

  private def decide(list: VulkanCommandList, isGivenUp: Boolean): Unit = synchronized {
    for (i <- FastRange(batches.length)) {
      val batch = batches(i)
      if (batch.givenTo eq list) {
        batch.givenTo = null
        batch.isGivenUp = isGivenUp
      }
    }
  }

  /** what the lists that were given up had */
  private def takeBack(): Unit = synchronized {
    for (i <- FastRange(batches.length)) {
      val batch = batches(i)
      if (batch.isGivenUp) {
        for (k <- FastRange(batch.count)) {
          val slot = batch.slots(k)
          if (places(slot) == RecordChanges.placeOf(batch.number, k)) {
            places(slot) = RecordChanges.placeOf(open.number, open.count)
            open.add(batch, k)
          }
        }
        batch.isGivenUp = false
      }
    }
  }

  private def openBatch(): RecordBatch[T] = synchronized {
    var i = 0
    while (i < batches.length && !batches(i).isFree) i += 1
    if (i == batches.length) batches += new RecordBatch[T]
    filled += 1
    batches(i).number = filled
    batches(i).count = 0
    batches(i)
  }
}


object RecordChanges {
  inline def apply[T](records: GrowingBuffer[VulkanBuffer[T]], compiler: ShaderCompiler)(using GpuStruct[T], VulkanDevice): RecordChanges[T] = {
    given GpuStruct[RecordChangesPush[T]] = GpuStruct.derived
    new RecordChanges(records, compiler)
  }

  /** changes a group of the shader makes */
  private inline val groupSize = 64
  /** 65 535 groups in a row are what every device has */
  private inline val mostInDispatch = 65_535 * groupSize

  /** Puts the changes of all `kinds` into their places, in one bracket, or in none where nothing has changed. What `list` does after it
   * finds in each of [[records]], completed, the last record of every slot.
   *
   * Lists are submitted in the order of these calls. The changes of one that is given up are in the next call again. */
  def scatter(list: VulkanCommandList, kinds: ArraySeq[RecordChanges[?]]): Unit = {
    var some = false
    for (i <- FastRange(kinds.length)) some |= kinds(i).give(list)
    if (some) {
      list.compute("changes") { compute =>
        for (i <- FastRange(kinds.length)) kinds(i).dispatch(compute)
      }
    }
  }

  private def placeOf(batch: Int, place: Int): Long = batch.toLong << 32 | place

  private def batchOf(place: Long): Int = (place >>> 32).toInt

  def shader(push: GpuStruct[?]): GlslPiece = new GlslPiece("record_changes", ArraySeq(push),
    s"""// gives: void main()
       |layout(local_size_x = $groupSize) in;
       |layout(push_constant) uniform Push { RecordChangesPush push; };
       |void main() {
       |  int i = int(gl_GlobalInvocationID.x);
       |  if (i < push.count) push.to.at[push.slots.at[i]] = push.records.at[i];
       |}
       |""".stripMargin)
}
