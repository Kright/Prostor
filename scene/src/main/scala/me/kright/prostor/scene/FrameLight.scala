package me.kright.prostor.scene

import me.kright.prostor.view.Viewpoint
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.GpuUntypedAddress

/** What a [[SceneLighting]] has made for one list: `light` of its functions is the address. */
trait FrameLight {
  /** that has made it: a scene with another one refuses this light, whose data its shaders would read as garbage */
  def lighting: SceneLighting

  def address: GpuUntypedAddress

  /** refuses a view that this light was not written for */
  def requireFor(viewpoint: Viewpoint): Unit = ()

  /** the next bracket of `list` draws by it: declares what other brackets have written */
  def declareReads(list: VulkanCommandList): Unit = ()
}
