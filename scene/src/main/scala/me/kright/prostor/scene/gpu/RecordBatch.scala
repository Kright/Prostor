package me.kright.prostor.scene.gpu

import me.kright.prostor.scene.given
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.{GpuArray, GpuStruct}

import java.lang.foreign.{Arena, MemorySegment}

/** Changes that go to the GPU together. Its fields belong to the [[RecordChanges]], which uses the object again. */
private[scene] final class RecordBatch[T](using struct: GpuStruct[T]) {
  /** of each filling another one, never 0 */
  var number = 0
  var count = 0
  /** the list that has it and is not submitted yet */
  var givenTo: VulkanCommandList | Null = null
  /** that list will never run */
  var isGivenUp = false

  private var room = 256
  var slots: GpuArray[Int] = GpuArray.allocate[Int](room)(using Arena.ofAuto().nn)
  var records: GpuArray[T] = GpuArray.allocate[T](room)(using Arena.ofAuto().nn)

  /** no list and no caller needs what it holds */
  def isFree: Boolean = givenTo == null && !isGivenUp

  def reserveOne(): Unit = if (count == room) grow()

  /** the change `index` of another batch as the last one of this */
  def add(from: RecordBatch[T], index: Int): Unit = {
    reserveOne()
    copy(from, index, count)
    count += 1
  }

  /** the last change takes the place of the one that goes */
  def remove(index: Int): Unit = {
    count -= 1
    if (index < count) copy(this, count, index)
  }

  private def copy(from: RecordBatch[T], index: Int, to: Int): Unit = {
    val bytes = struct.kind.size
    slots(to) = from.slots(index)
    MemorySegment.copy(from.records.segment, index.toLong * bytes, records.segment, to.toLong * bytes, bytes)
  }

  /** The old memory is left to the garbage collector: the close of a shared arena would hold the loop up until every thread has answered. */
  private def grow(): Unit = {
    val longer = Arena.ofAuto().nn
    val slotsBefore = slots
    val recordsBefore = records
    room *= 2
    slots = GpuArray.allocate[Int](room)(using longer)
    records = GpuArray.allocate[T](room)(using longer)
    slots.segment.copyFrom(slotsBefore.segment)
    records.segment.copyFrom(recordsBefore.segment)
  }
}
