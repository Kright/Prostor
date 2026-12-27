package me.kright.prostor.smoke

/** How much of red and of blue light smoke stops, by that of green: 1 for as much. What is seen through smoke that stops more blue is brown. */
final case class SmokeHue(red: Double, blue: Double) derives CanEqual {
  require(red > 0 && red <= 4 && blue > 0 && blue <= 4, s"smoke stops 0 to 4 times as much of red and blue as of green, not $this")

  private[smoke] val unlike: SmokeUnlike = SmokeUnlike(red - SmokeHue.fineRed, blue - SmokeHue.fineBlue)
}


object SmokeHue {
  private inline val fineRed = 0.8
  private inline val fineBlue = 1.3

  /** of soot and burnt rubber, whose grains are finer than the waves of light */
  val fine: SmokeHue = SmokeHue(fineRed, fineBlue)
  /** of drops and dust from half a micrometre on: oil, water, earth */
  val grey: SmokeHue = SmokeHue(red = 1, blue = 1)
}
