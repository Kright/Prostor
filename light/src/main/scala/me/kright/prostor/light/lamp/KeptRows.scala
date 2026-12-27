package me.kright.prostor.light.lamp

import me.kright.prostor.scene.gpu.ScratchBuffer
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}
import me.kright.prostor.vulkan.{VulkanBuffer, VulkanCommandList, VulkanDevice}

import java.util.BitSet

/** Rows by number on the GPU: a list writes those alone that have changed since the one before. */
private[light] final class KeptRows[T](label: String)(using struct: GpuStruct[T], device: VulkanDevice) extends KeptMemory {
  private val buffer = new ScratchBuffer[T](label)
  /** rows that it has room for */
  private var room = 0
  private val changed = new BitSet

  def change(number: Int): Unit = changed.set(number)

  override def changeAll(): Unit = changed.set(0, room)

  /** by the last [[send]] */
  private[light] def kept: VulkanBuffer[T] = buffer.buffer

  /** @param row of the first `count`, as they are now; it is asked for those that have changed and for some between them */
  inline def send(list: VulkanCommandList, count: Int)(inline row: Int => T): GpuAddress[T] = {
    val isFirst = give(list)
    if (isFirst || count <= room && nextChanged(from = 0, count) == count) {
      val to = reserve(count)
      var next = nextChanged(from = 0, count)
      while (next < count) {
        // a `var` that `writeAll` sees would be an object
        val first = next
        val end = endOfChange(first, count)
        val taken = list.takeTransient(struct, end - first)
        GpuStruct.writeAll[T](end - first, list.transients.segment, list.transients.offset)(i => row(first + i))
        list.copyTaken(taken, to, first)
        next = nextChanged(end, count)
      }
      to.address
    }
    else list.write(count)(row)
  }

  /** the steps of [[send]], which is inline
   *
   * @return for `count` rows and one at least */
  def reserve(count: Int): VulkanBuffer[T] = {
    val to = buffer.reserve(Math.max(count, 1))
    if (to.count != room) {
      room = to.count
      changeAll()
    }
    to
  }

  /** `count` if there is none */
  def nextChanged(from: Int, count: Int): Int = {
    val next = changed.nextSetBit(from)
    if (next < 0 || next > count) count else next
  }

  /** where the rows end that one copy takes, which are changed no more */
  def endOfChange(first: Int, count: Int): Int = {
    var end = Math.min(changed.nextClearBit(first), count)
    var next = nextChanged(end, count)
    while (next < count && next - end < KeptRows.gap) {
      end = Math.min(changed.nextClearBit(next), count)
      next = nextChanged(end, count)
    }
    changed.clear(first, end)
    end
  }

  override def close(): Unit = buffer.close()
}


private[light] object KeptRows {
  /** rows written for nothing that cost less than a copy more */
  private inline val gap = 16
}
