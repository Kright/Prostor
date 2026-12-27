package me.kright.prostor.tone

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.glsl.CoveringProgram
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuSampler, GpuStruct, GpuTextureArray, Pad}

/** The mips of a picture that is drawn anew, a mirror or a screen in the world, for who reads it smaller than it is. Any thread. */
final class PictureMips(compiler: ShaderCompiler)(using device: VulkanDevice) extends AutoCloseable {
  private val program = new CoveringProgram("mips", ToneGlsl.mips, compiler)
  private val linear = device.samplers(VulkanSamplerInfo(VulkanFilter.Linear, VulkanWrap.ClampToEdge, VulkanWrap.ClampToEdge))
  private val levelsOf = new PerImage[MipPasses](new MipPasses(_))

  /** Each mip out of the one before: the mean of the texels under it, whatever the size. After the last pass into the first mip, before those who read.
   *
   * @param image with `mipLevels` and `target`; encoded colours are averaged as light where the image is `Rgba8Srgb` or has it among its `viewFormats` */
  def fill(list: VulkanCommandList, image: VulkanImage): Unit = {
    val levels = levelsOf.of(image)
    for (i <- FastRange(levels.passes.length)) {
      list.render(levels.passes(i))(render => program.draw(render)(MipPush(levels.views(i).textureArray, linear)))
    }
  }

  override def close(): Unit = program.close()
}


private[tone] final case class MipPush(from: GpuTextureArray, linear: GpuSampler, pad: Pad[8] = Pad()) derives GpuStruct
