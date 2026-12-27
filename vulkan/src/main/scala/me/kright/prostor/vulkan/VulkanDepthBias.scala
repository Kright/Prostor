package me.kright.prostor.vulkan

/** Added to the depth of a triangle before it is compared and written: what is above 0 brings it nearer under a reversed depth.
 *
 * @param steps  of a depth of 32 bits, at the nearest point of the triangle: parts of about 10⁻⁷ of the distance
 * @param pixels by so much as the depth of the triangle changes over them: its plane, moved across the picture */
final case class VulkanDepthBias(steps: Float, pixels: Float) derives CanEqual


object VulkanDepthBias {
  val none: VulkanDepthBias = VulkanDepthBias(steps = 0, pixels = 0)
}
