package me.kright.prostor.smoke

/** The shares of red, green and blue light that a grain scatters; the rest it takes. Thick smoke is deeper in colour: light goes from grain to grain there. */
final case class SmokeColor(r: Double, g: Double, b: Double) derives CanEqual {
  require(r >= 0 && r <= 1 && g >= 0 && g <= 1 && b >= 0 && b <= 1, s"a grain scatters 0 to 1 of the light, not $this")
}


object SmokeColor {
  /** of drops and rubber: almost all */
  val white: SmokeColor = SmokeColor(0.99, 0.99, 0.99)
}
