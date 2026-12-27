package me.kright.prostor.stars

/** A star that changes, by its magnitudes.
 *
 * @param isBrightMostly it stays at its brightest and fades for hours, as Algol does, or once in years */
final case class BrightnessRange(brightest: Double, faintest: Double, isBrightMostly: Boolean = false) {
  def usual: Double = if (isBrightMostly) brightest else (brightest + faintest) / 2
}
