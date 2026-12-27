package me.kright.prostor.light.lamp

import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

import java.lang.foreign.{MemorySegment, ValueLayout}
import java.util.Arrays
import scala.collection.immutable.ArraySeq

/** What shaders read of a [[LampBlocks]] or a [[LampCube]]: blocks of 64 cells, by y, z and x, and lists of lamps. A cell without lamps is 0;
 * above 0 it is where the numbers of its lamps are, in 23 bits, and above those how many: 255 for so many or more, they are told before the
 * first one; below 0 it is cut, and the block of it is at `-cell`. */
private[light] final class LampNumbers {
  var all = new Array[Int](1 << 10)
  private var count = 0
  /** another one after each [[clear]] */
  private var clears = 0L

  def size: Int = count

  def bytes: Int = 4 * count

  def version: Long = clears

  def clear(): Unit = {
    count = 0
    clears += 1
  }

  /** room for `length` numbers, of any content
   *
   * @return where they begin */
  def take(length: Int): Int = {
    val first = count
    count += length
    if (count > LampNumbers.most) throw new IllegalStateException(s"a grid of lamps takes over ${LampNumbers.most} numbers: too many lamps reach too far")
    if (count > all.length) all = Arrays.copyOf(all, Math.max(count, 2 * all.length))
    first
  }

  def takeBlock(): Int = {
    val first = take(LampBlock.size)
    Arrays.fill(all, first, first + LampBlock.size, 0)
    first
  }

  /** room for the lamps of a cell
   *
   * @return where the first of them goes */
  def takeList(cell: Int, lamps: Int): Int = {
    val isLong = lamps >= LampNumbers.longList
    val taken = take(if (isLong) lamps + 1 else lamps)
    val first = if (isLong) taken + 1 else taken
    if (isLong) all(taken) = lamps
    all(cell) = Math.min(lamps, LampNumbers.longList) << LampNumbers.placeBits | first
    first
  }

  def firstOf(cell: Int): Int = all(cell) & (1 << LampNumbers.placeBits) - 1

  def countOf(cell: Int): Int = {
    val told = all(cell) >>> LampNumbers.placeBits
    if (told == LampNumbers.longList) all(firstOf(cell) - 1) else told
  }

  def lampsOf(cell: Int): ArraySeq[Int] = ArraySeq.unsafeWrapArray(all.slice(firstOf(cell), firstOf(cell) + countOf(cell)))

  def write(list: VulkanCommandList): GpuAddress[Int] = {
    val address = list.takeTransient(GpuStruct[Int], count)
    MemorySegment.copy(all, 0, list.transients.segment, ValueLayout.JAVA_INT, list.transients.offset, count)
    GpuAddress(address)
  }
}


private[light] object LampNumbers {
  inline val placeBits = 23
  inline val longList = 255
  private inline val most = 1 << placeBits
}
