package me.kright.prostor.tone

import me.kright.prostor.view.HdrPicture
import me.kright.prostor.glsl.CoveringProgram
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

/**
 * A picture by which a player sets a [[Screen]], shown pixel by pixel: one that is scaled lies about gamma. In the middle, from the top:
 *
 *  - `black`: five marks on black, each twice as bright as the one before. Raised until the first is hardly seen.
 *  - `gamma`: a grey patch in fine lines of black and white, of half their light. Changed until it is lost in them from afar.
 *  - `peak`: squares of it in the brightest the signal can say. Raised until they are hardly seen: more the screen does not show. An sRGB one
 *    has none, its peak is the brightest it can say.
 *
 * At both edges the same bars, white paper, three greys, red, green and blue: a neighbour is matched to them by `white`, `gamma`, the shares of
 * the colours and `saturation`.
 *
 * As a tone it is shown by each display in place of the picture. */
final class ScreenChart(compiler: ShaderCompiler)(using VulkanDevice) extends Tone {
  val program: CoveringProgram = new CoveringProgram("screen_chart", ToneGlsl.screenChart, compiler)

  private val passes = new ShownPasses

  /** over the whole of an image that a tone could draw into */
  def draw(list: VulkanCommandList, shown: VulkanImage, screen: Screen): Unit = {
    val pass = passes.into(shown, screen.signal)
    val onto = list.write(screen.data)
    list.render(pass)(render => program.draw(render)(ScreenChartPush(onto, shown.info.width, shown.info.height)))
  }

  override def drawPart(list: VulkanCommandList, picture: HdrPicture, shown: VulkanImage, x: Int, y: Int, screen: Screen): Unit = draw(list, shown, screen)

  override def close(): Unit = program.close()
}


private[tone] final case class ScreenChartPush(onto: GpuAddress[ScreenData], width: Int, height: Int) derives GpuStruct
