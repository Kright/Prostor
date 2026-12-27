package me.kright.prostor.smoke

/** What the picture of smoke costs and how fine it is; another one between two frames is a change.
 *
 * @param texel     radians between two ways smoke is computed along, some pixels: straight ahead, less above and below; puffs far away blur when it is coarse
 * @param slices    how many pieces such a way is cut into, up to 280 m: how exact smoke is around the eye and around what stands in it. Beyond them there are more, as `farthest` asks
 * @param firstCell m, of the finest cells of light around the eye: a shadow is as sharp
 * @param mostPuffs over a half of it puffs give themselves to each other sooner; bounds the time of all
 * @param castsShadow on the ground, on cars and houses; on itself always
 * @param lamps     whether lamps shine into it and things shade it, for smoke that was made with them
 * @param farthest  m: smoke is drawn up to here, and fades over the last fifth of it. Over 280 the air and the clouds before smoke are before it too
 * @param hue       of all smoke there is */
final case class SmokeSettings(texel: Double = 0.0034,
                               slices: Int = 48,
                               firstCell: Double = 0.35,
                               mostPuffs: Int = 4096,
                               castsShadow: Boolean = true,
                               lamps: Boolean = true,
                               farthest: Double = 280,
                               hue: SmokeHue = SmokeHue.fine) derives CanEqual {
  require(texel >= 0.0005 && texel <= 0.05, s"ways through smoke are 0.0005 to 0.05 radians from each other, not $texel")
  require(slices >= 8 && slices <= 48, s"8 to 48 slices of smoke, not $slices")
  require(firstCell > 0.05 && firstCell <= 2, s"cells of smoke are from 0.05 to 2 m, not $firstCell")
  require(farthest >= 20 && farthest <= 1500, s"smoke is drawn up to 20 to 1500 m, not $farthest")
  require(mostPuffs >= 64 && mostPuffs <= SmokeNumbers.mostPuffs, s"64 to ${SmokeNumbers.mostPuffs} puffs, not $mostPuffs")

  /** whether the air before smoke is before it too */
  private[smoke] def isFar: Boolean = farthest > SmokeSettings.usualFarthest
}


object SmokeSettings {
  /** m: up to here go the `slices` */
  private[smoke] val usualFarthest = 280.0

  /** for a card that shares its memory with the CPU, before a display of 1280 x 800: smoke far away is softer */
  val light: SmokeSettings = SmokeSettings(texel = 0.0085)
}
