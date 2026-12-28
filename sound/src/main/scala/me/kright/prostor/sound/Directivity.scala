package me.kright.prostor.sound

import me.kright.prostor.sound.mixing.StateFilter

/** How much less is heard behind a thing than ahead of it, beside it half of that: [[SoundSource.directivity]].
 *
 * @param lowDb  right behind it, far below `hertz`: 0 or less. Long waves go round what sounds, so it is mostly near 0
 * @param highDb the same far above it
 * @param hertz  between them. About 110 / the width in metres of what sounds */
final case class Directivity(lowDb: Double, highDb: Double, hertz: Double = 1500) derives CanEqual {
  require(lowDb >= -100 && lowDb <= 0 && highDb >= -100 && highDb <= 0 && hertz >= 20 && hertz <= 20_000, s"-100 to 0 dB behind, and 20 to 20000 Hz between low and high, not $lowDb, $highDb, $hertz")

  /** what goes to all sides together, as a gain: walls throw back that */
  private[sound] val lowAround: Double = Directivity.around(lowDb)
  private[sound] val highAround: Double = Directivity.around(highDb)
  /** of a low-pass of the first order by trapezoids: how far it goes in half a sample */
  private[sound] val step: Double = StateFilter.warped(hertz) / (1 + StateFilter.warped(hertz))

  def isNone: Boolean = lowDb == 0 && highDb == 0
}


object Directivity {
  /** as loud on all sides, which costs nothing */
  val none: Directivity = Directivity(0, 0)
  /** the end of an exhaust, 7 cm wide */
  val pipe: Directivity = Directivity(0, -10)

  /** the root of the mean power over a ball: the share behind, 0 to 1, that is multiplied with the decibels is as often one as another there */
  private def around(db: Double): Double = {
    val nepers = -db * Math.log(10) / 10
    if (nepers < 1e-6) 1 else Math.sqrt((1 - Math.exp(-nepers)) / nepers)
  }
}
