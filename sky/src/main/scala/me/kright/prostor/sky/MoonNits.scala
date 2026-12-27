package me.kright.prostor.sky

/** cd/m² of the moon through the air
 *
 * @param lit  of the middle of a full one
 * @param dark where the Earth alone shines on it */
private[sky] final case class MoonNits(lit: Double, dark: Double)


private[sky] object MoonNits {
  val none: MoonNits = MoonNits(0, 0)
}
