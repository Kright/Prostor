package me.kright.prostor.raytracing

import me.kright.prostor.scene.cull.VersionMade
import me.kright.prostor.scene.gpu.ScratchBuffer
import me.kright.prostor.vulkan.struct.GpuUntypedAddress
import me.kright.prostor.vulkan.{VulkanBuffer, VulkanCommandList, VulkanDevice, VulkanListWatcher}

import java.lang.foreign.{Arena, MemorySegment, ValueLayout}

/** The address of a structure for each version of a mesh, by its number: here and, after [[send]], on the GPU. */
private[raytracing] final class RayTable(using VulkanDevice) extends VulkanListWatcher, AutoCloseable {
  private var addresses: MemorySegment = MemorySegment.NULL
  private val rows = new ScratchBuffer[VersionMade]("rays/bottoms")
  private var size = 0
  /** rows from `firstDirty` until `dirtyEnd` differ from those on the GPU */
  private var firstDirty = 0
  private var dirtyEnd = 0

  def buffer: VulkanBuffer[VersionMade] = rows.buffer

  def apply(version: Int): GpuUntypedAddress = GpuUntypedAddress(if (version < size) addresses.getAtIndex(ValueLayout.JAVA_LONG, version) else 0L)

  def update(version: Int, address: GpuUntypedAddress): Unit = {
    addresses.setAtIndex(ValueLayout.JAVA_LONG, version, address.bits)
    change(version, version + 1)
  }

  /** has room for so many */
  def fit(versions: Int): Unit = if (versions > size) {
    val longer = Arena.ofAuto().allocate(versions * 8L, 16)
    longer.copyFrom(addresses)
    addresses = longer
    rows.fit(versions)
    size = versions
    change(0, versions)
  }

  def send(list: VulkanCommandList): Unit = if (dirtyEnd > 0) {
    list.watch(this)
    list.copy(addresses.asSlice(firstDirty * 8L, (dirtyEnd - firstDirty) * 8L), buffer, firstDirty)
    dirtyEnd = 0
  }

  override def submitted(list: VulkanCommandList): Unit = ()

  override def givenUp(list: VulkanCommandList): Unit = change(0, size)

  override def close(): Unit = rows.close()

  private def change(from: Int, until: Int): Unit = {
    firstDirty = if (dirtyEnd == 0) from else Math.min(firstDirty, from)
    dirtyEnd = Math.max(dirtyEnd, until)
  }
}
