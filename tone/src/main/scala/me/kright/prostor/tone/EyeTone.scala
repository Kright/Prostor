package me.kright.prostor.tone

import me.kright.prostor.view.{HdrPicture, Radiance, Viewpoint}
import me.kright.prostor.glsl.CoveringProgram
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuTextureArray}

import scala.collection.immutable.ArraySeq

/**
 * What an eye sees, on a screen that is thousands of times darker than the sun. Up to [[highlightsFrom]] of what the screen shows a pixel is
 * what was drawn. Above it brightness is bent; a colour keeps its hue at first, then goes to white, orange by way of yellow, a red lamp by way of pink. What is dark in cd/m²
 * loses its colours, as for the rods of an eye.
 *
 * @param glare       null for none; not closed with it
 * @param hidesBands  whether half a step of the signal is added in a pattern that stands still on the screen */
final class EyeTone(compiler: ShaderCompiler, glare: Glare | Null = null, var hidesBands: Boolean = false)(using VulkanDevice) extends Tone {
  val program: CoveringProgram = new CoveringProgram("eye_tone", ToneGlsl.eyeTone, compiler)

  /** The light that is shown as white, of an [[EyeAdaptation]] or any other; that of a screen by default. It is read at each `draw`. */
  var white: LightColor = new LightColor

  private var currentHighlightsFrom = 0.6
  private val passes = new ShownPasses
  private val reader = new GlareReader(glare)

  /** The share of the peak of the screen, white of one that is not of HDR, from which light is bent to fit under it: [[EyeTone.softest]] to [[EyeTone.hardest]]. The less it is, the less white are
   * clouds and snow in the sun; what is under it stays as it was drawn. May be set between two frames. */
  def highlightsFrom: Double = currentHighlightsFrom

  def highlightsFrom_=(share: Double): Unit = {
    require(share >= EyeTone.softest && share <= EyeTone.hardest, s"highlightsFrom is from ${EyeTone.softest} to ${EyeTone.hardest}, not $share")
    currentHighlightsFrom = share
  }

  override def prepare(list: VulkanCommandList, viewpoint: Viewpoint, picture: HdrPicture, screens: ArraySeq[Screen]): Unit = {
    if (glare != null) glare.draw(list, viewpoint, picture, screens)
  }

  override def drawPart(list: VulkanCommandList, picture: HdrPicture, shown: VulkanImage, x: Int, y: Int, screen: Screen): Unit = {
    val pass = passes.into(picture, shown, x, y, screen.signal)
    val onto = list.write(screen.data)
    val knee = highlightsFrom
    list.render(pass) { render =>
      program.draw(render)(EyeTonePush(onto, reader.write(list, picture), picture.resolved.whole.textureArray, x, y,
        nitsOfWhite = (1 / picture.exposure).toFloat,
        gains = Radiance(white.gainOfLongs, white.gainOfMediums, white.gainOfShorts),
        pattern = if (hidesBands) EyeTone.stepOf(screen.signal) else 0f,
        hasGains = if (white.isWhite) 0 else 1,
        knee = knee.toFloat,
        pole = knee.toFloat - (1 - knee).toFloat,
        roomSquared = ((1 - knee) * (1 - knee)).toFloat))
    }
  }

  override def close(): Unit = program.close()
}


object EyeTone {
  /** the least [[EyeTone.highlightsFrom]]: a grey card by day is 0.18 of white and stays as it is */
  val softest: Double = 0.2

  /** the largest one: by 1 all that is brighter than the peak would be one flat patch */
  val hardest: Double = 0.9

  /** in steps of 8 bits; scRGB has none that can be seen */
  private def stepOf(signal: VulkanSignal): Float = signal match {
    case VulkanSignal.Srgb8 => 1f
    case VulkanSignal.Srgb10 | VulkanSignal.Hdr10 => 255f / 1023
    case VulkanSignal.ScRgb => 0f
  }
}


/** @param nitsOfWhite cd/m²
 * @param gains       of the cones of an eye that is used to a light
 * @param pattern     steps of 8 bits
 * @param hasGains    0 for an eye that is used to white: no bit is changed then
 * @param knee        of the peak
 * @param pole        `2 * knee - 1`, as a difference of two floats, and `roomSquared` is `(1 - knee)²`, from doubles: so 0.6 is to the bit what the drivers made of constants */
private[tone] final case class EyeTonePush(onto: GpuAddress[ScreenData], glare: GpuAddress[GlareData], picture: GpuTextureArray, x: Int, y: Int, nitsOfWhite: Float,
                                              gains: Radiance, pattern: Float, hasGains: Int, knee: Float, pole: Float, roomSquared: Float) derives GpuStruct
