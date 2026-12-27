package me.kright.prostor.sky

import me.kright.prostor.vulkan.*

/** what computes the pictures of clouds */
private[sky] final class CloudPrograms(compiler: ShaderCompiler)(using VulkanDevice) extends AutoCloseable {
  private val all = new KnownPrograms(compiler)
  val billows: VulkanProgram = all.program(CloudGlsl.billows)
  val map: VulkanProgram = all.program(CloudGlsl.map)
  val shadow: VulkanProgram = all.program(CloudGlsl.shadow)
  val penumbra: VulkanProgram = all.program(CloudGlsl.penumbra)
  val raw: VulkanProgram = all.program(CloudGlsl.raw)
  val air: VulkanProgram = all.program(CloudGlsl.airUnder)
  val panorama: VulkanProgram = all.program(CloudGlsl.panorama)
  val high: VulkanProgram = all.program(CloudGlsl.high)
  val near: VulkanProgram = all.program(CloudGlsl.near)
  val mirrored: VulkanProgram = all.program(CloudGlsl.mirrored)
  val seen: VulkanProgram = all.program(CloudGlsl.seen)
  val mix: VulkanProgram = all.program(CloudGlsl.mix)

  /** whether the pictures are of other shaders than at the last call */
  def areOther(): Boolean = all.areOther()

  override def close(): Unit = all.close()
}
