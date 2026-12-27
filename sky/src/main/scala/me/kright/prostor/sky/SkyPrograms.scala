package me.kright.prostor.sky

import me.kright.prostor.vulkan.*

/** what fills the tables */
private[sky] final class SkyPrograms(compiler: ShaderCompiler)(using VulkanDevice) extends AutoCloseable {
  private val all = new KnownPrograms(compiler)
  val transmittance: VulkanProgram = all.program(SkyGlsl.transmittance)
  val scattered: VulkanProgram = all.program(SkyGlsl.scattered)
  val groundLight: VulkanProgram = all.program(SkyGlsl.groundLight)
  val seen: VulkanProgram = all.program(SkyGlsl.seen)
  val aerial: VulkanProgram = all.program(SkyGlsl.aerial)
  val mirrored: VulkanProgram = all.program(SkyGlsl.mirrored)
  val illuminance: VulkanProgram = all.program(SkyGlsl.illuminance)

  /** whether the tables are of other shaders than at the last call */
  def areOther(): Boolean = all.areOther()

  override def close(): Unit = all.close()
}


private[sky] object SkyPrograms {
  /** groups of 8 x 8 texels over a table */
  def dispatch(compute: VulkanComputeCommands, width: Int, height: Int): Unit = {
    compute.dispatch(Math.ceilDiv(width, 8), Math.ceilDiv(height, 8), 1)
  }

  /** an image that they fill, for the caller to close */
  def table(label: String, size: TableSize, layers: Int = 0, format: VulkanFormat = VulkanFormat.Rgba16Float, mips: Int = 1)(using VulkanDevice): VulkanImage = {
    new VulkanImage(VulkanImageInfo(label, format, size.width, size.height, mipLevels = mips, layers = layers, storage = true))
  }
}
