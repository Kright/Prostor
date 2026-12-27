package me.kright.prostor.light.shadow

import me.kright.prostor.light.given
import me.kright.prostor.light.lamp.KeptMemory
import me.kright.prostor.scene.gpu.ScratchBuffer
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice, VulkanSlice}

/** What [[MapRowPlacer]] writes. */
private[light] final class PlacedRows(using VulkanDevice) extends KeptMemory {
  private val written = new ScratchBuffer[LampMapRow]("lamps/maps/placed")
  private var read = new ScratchBuffer[LampMapRow]("lamps/maps/shown")
  private var ofWritten: VulkanSlice[LampMapRow] | Null = null
  private var ofRead: VulkanSlice[LampMapRow] | Null = null

  def makeRoom(count: Int): Unit = {
    written.reserve(count)
    read.reserve(count)
  }

  def reserve(list: VulkanCommandList, count: Int): Unit = {
    if (!give(list)) {
      read.close()
      read = new ScratchBuffer("lamps/maps/shown")
    }
    ofWritten = partOf(written, count, ofWritten)
    ofRead = partOf(read, count, ofRead)
  }

  /** where the pass writes, good until the next [[reserve]]; so is [[shown]] */
  def placed: VulkanSlice[LampMapRow] = ofWritten.nn

  /** a copy of them for shaders, which declare nothing */
  def shown: VulkanSlice[LampMapRow] = ofRead.nn

  /** @param last is given again if it fits: a new one each frame would be garbage */
  private def partOf(rows: ScratchBuffer[LampMapRow], count: Int, last: VulkanSlice[LampMapRow] | Null): VulkanSlice[LampMapRow] = {
    val buffer = rows.reserve(count)
    if (last != null && last.count == count && (last.buffer eq buffer)) last
    else buffer.slice(0, count)
  }

  /** each list writes all of them */
  override def changeAll(): Unit = ()

  override def close(): Unit = {
    written.close()
    read.close()
  }
}
