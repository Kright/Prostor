package me.kright.prostor.tone

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.prostor.vulkan.struct.GpuStruct

/** A [[Screen]] for a shader.
 *
 * @param signal      the `ordinal` of the [[me.kright.prostor.vulkan.VulkanSignal]]
 * @param paper       `Screen.paperLight`
 * @param perHeadroom 1 / headroom, for a division by 1 may change a bit
 * @param still       of white, the light that gamma leaves as it is
 * @param perGamma    1 / gamma
 * @param black       of `still`, as sRGB encodes it */
final case class ScreenData(signal: Int, paper: Float, headroom: Float, perHeadroom: Float, still: Float, perGamma: Float, black: Float,
                            saturation: Float, red: Float, green: Float, blue: Float) derives GpuStruct


object ScreenData {
  def apply(screen: Screen): ScreenData = {
    val still = Math.min(screen.headroom, 1)
    ScreenData(
      signal = screen.signal.ordinal,
      paper = screen.paperLight.toFloat,
      headroom = screen.headroom.toFloat,
      perHeadroom = (1 / screen.headroom).toFloat,
      still = still.toFloat,
      perGamma = (1 / screen.gamma).toFloat,
      black = SrgbCurve.fromLinear(screen.black / screen.white / still).toFloat,
      saturation = screen.saturation.toFloat,
      red = screen.red.toFloat,
      green = screen.green.toFloat,
      blue = screen.blue.toFloat)
  }
}
