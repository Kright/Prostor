package me.kright.prostor.imgui

import me.kright.prostor.vulkan.struct.{GpuHandle, GpuTexture}
import me.kright.prostor.vulkan.VulkanImageView

/** what ImGui knows a picture by, its `ImTextureID` */
object ImGuiTexture {
  /** ImGui's "no texture" */
  inline val none = 0L

  private inline val linearBit = 1L << 32

  /** For `ImGui.image` and `ImDrawList.addImage`: one layer of any image with one sample, good until the image is closed. It is shown as it is;
   * what a sampler decodes, for the format is of sRGB, is encoded again. */
  def of(view: VulkanImageView): Long = {
    val id = view.texture.index + 1L
    if (view.format.srgb) id | linearBit else id
  }

  private[imgui] def handleOf(id: Long): GpuTexture = GpuHandle((id - 1).toInt)

  private[imgui] def isLinear(id: Long): Boolean = (id & linearBit) != 0
}
