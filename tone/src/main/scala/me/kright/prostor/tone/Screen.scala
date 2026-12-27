package me.kright.prostor.tone

import me.kright.prostor.view.SavedFields
import me.kright.prostor.vulkan.VulkanSignal

import scala.collection.immutable.ArraySeq

/**
 * A screen, and what a player corrects for the one at hand. Plain numbers: for a menu and a file, a change between two frames costs nothing.
 *
 * Nobody tells how bright an sRGB screen is, so `white`, `peak` and `black` are of any unit there: their ratios count.
 *
 * @param signal     what it is sent
 * @param white      cd/m² of white paper: the brightness of all there is
 * @param peak       cd/m² of the brightest it shows; of an sRGB screen that of the whole signal
 * @param black      cd/m² of the darkest it tells from black: what is darker is lifted towards it
 * @param gamma      above 1 what is darker than white is brighter, for a screen that shows it too dark; black and white stay, or the peak if white is over it
 * @param saturation 1, or less for a screen with stronger colours than sRGB
 * @param red        a share of its light, as `green` and `blue`: under 1 for a screen whose white has too much of it */
final case class Screen(signal: VulkanSignal = VulkanSignal.Srgb8,
                        white: Double = Screen.paper,
                        peak: Double = Screen.paper,
                        black: Double = 0,
                        gamma: Double = 1,
                        saturation: Double = 1,
                        red: Double = 1,
                        green: Double = 1,
                        blue: Double = 1) derives CanEqual {
  Screen.requireIn("white", white, 1, 10_000)
  Screen.requireIn("peak of white", headroom, 0.25, 100)
  Screen.requireIn("peak", peak, 1, 10_000)
  Screen.requireIn("black of white", black / Math.min(white, peak), 0, Screen.mostBlack)
  Screen.requireIn("gamma", gamma, 0.5, 2)
  Screen.requireIn("saturation", saturation, 0, 1)
  for ((name, share) <- ArraySeq("red" -> red, "green" -> green, "blue" -> blue)) Screen.requireIn(name, share, 0, 1)

  /** kept, for a frame allocates nothing */
  val data: ScreenData = ScreenData(this)

  /** the brightest it shows, of white */
  def headroom: Double = peak / white

  /** white paper in the signal: a share of the whole for sRGB, cd/m² for HDR */
  def paperLight: Double = if (signal.isHdr) white else white / peak

  /** The same where a window has another signal than was asked for. Nobody knows the peak of HDR from that of sRGB, nor the other way: it is that
   * of white then. */
  def sent(signal: VulkanSignal): Screen =
    if (signal == this.signal) this
    else if (signal.isHdr == this.signal.isHdr) copy(signal = signal)
    else copy(signal = signal, peak = white)

  /** for a file: a line for each number, `white = 203.0` */
  def text: String = SavedFields.textOf(this)
}


object Screen {
  /** cd/m² of white paper in a picture for HDR (ITU-R BT.2408) */
  inline val paper = 203.0

  /** of white: from there on the lift of the dark would turn its order round */
  private inline val mostBlack = 0.05

  /** an sRGB one, nothing is corrected */
  val neutral: Screen = Screen()
  val allNeutral: ArraySeq[Screen] = ArraySeq(neutral)

  /** the reverse of `text`: what is not named is as by default, unknown names are passed over */
  def parse(text: String): Screen = read(new SavedFields(text, what = "a screen"))

  /** of a file with more in it */
  private[prostor] def read(saved: SavedFields): Screen = {
    Screen(
      signal = saved.read("signal", neutral.signal)(name => VulkanSignal.values.find(_.toString == name)),
      white = saved.read("white", neutral.white)(_.toDoubleOption),
      peak = saved.read("peak", neutral.peak)(_.toDoubleOption),
      black = saved.read("black", neutral.black)(_.toDoubleOption),
      gamma = saved.read("gamma", neutral.gamma)(_.toDoubleOption),
      saturation = saved.read("saturation", neutral.saturation)(_.toDoubleOption),
      red = saved.read("red", neutral.red)(_.toDoubleOption),
      green = saved.read("green", neutral.green)(_.toDoubleOption),
      blue = saved.read("blue", neutral.blue)(_.toDoubleOption))
  }

  // NaN is in no range
  private def requireIn(name: String, value: Double, least: Double, greatest: Double): Unit = {
    if (!(value >= least && value <= greatest)) throw new IllegalArgumentException(s"a screen: $name is from $least to $greatest, not $value")
  }
}
