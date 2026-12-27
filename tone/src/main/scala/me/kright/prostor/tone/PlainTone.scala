package me.kright.prostor.tone

import me.kright.prostor.view.HdrPicture
import me.kright.prostor.glsl.CoveringProgram
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuTextureArray, Pad}

/** The plainest way from an [[HdrPicture]] to a screen: up to 0.8 of what the screen shows a pixel is what was drawn, above it brightness is bent
 * and never reaches the peak, the hue stays. Any thread. */
final class PlainTone(compiler: ShaderCompiler)(using VulkanDevice) extends Tone {
  val program: CoveringProgram = new CoveringProgram("tone", ToneGlsl.plainTone, compiler)

  private[tone] val passes = new ShownPasses

  override def drawPart(list: VulkanCommandList, picture: HdrPicture, shown: VulkanImage, x: Int, y: Int, screen: Screen): Unit = {
    val pass = passes.into(picture, shown, x, y, screen.signal)
    val onto = list.write(screen.data)
    list.render(pass)(render => program.draw(render)(TonePush(onto, picture.resolved.whole.textureArray, x, y, Pad())))
  }

  override def close(): Unit = program.close()
}


private[tone] final case class TonePush(onto: GpuAddress[ScreenData], picture: GpuTextureArray, x: Int, y: Int, pad: Pad[4]) derives GpuStruct
