package me.kright.prostor.raytracing

import me.kright.prostor.scene.gpu.ListOwned
import me.kright.prostor.vulkan.*

/** What one list traces through. */
private[raytracing] final class RayTop(memory: VulkanStructureMemory)(using VulkanDevice) extends ListOwned {
  private var largest: VulkanStructure | Null = null

  def structure: VulkanStructure = largest.nn

  /** @param room for instances */
  def begin(room: Int): Unit = {
    val before = largest
    if (before == null || before.most < room) {
      // the room of the old one is for the new one; if there is none for that, none is left here
      largest = null
      if (before != null) before.close()
      largest = VulkanStructure.ofInstances("rays/top", memory, room + room / 2)
    }
  }

  override def close(): Unit = {
    val last = largest
    if (last != null) last.close()
  }
}
