package me.kright.prostor.sound

/** What sound goes through, at the pressure of sea level.
 *
 * @param humidity relative, 0 to 1 */
final case class SoundAir(celsius: Double = 20, humidity: Double = 0.7) derives CanEqual {
  require(celsius >= -50 && celsius <= 60, s"air of -50 to 60 °C, not $celsius")
  require(humidity >= 0 && humidity <= 1, s"a humidity of 0 to 1, not $humidity")

  /** m/s */
  val speed: Double = 331.3 * Math.sqrt(1 + celsius / 273.15)

  private val kelvin = celsius + 273.15
  private val warmth = kelvin / 293.15
  /** % of it by molecules */
  private val water = 100 * humidity * Math.pow(10, 4.6151 - 6.8346 * Math.pow(273.16 / kelvin, 1.261))
  /** hertz at which the molecules of oxygen and of nitrogen lag most */
  private val oxygen = 24 + 4.04e4 * water * (0.02 + water) / (0.391 + water)
  private val nitrogen = (9 + 280 * water * Math.exp(-4.170 * (Math.pow(warmth, -1.0 / 3) - 1))) / Math.sqrt(warmth)
  private val byFriction = 1.84e-11 * Math.sqrt(warmth)
  private val byOxygen = Math.pow(warmth, -2.5) * 0.01275 * Math.exp(-2239.1 / kelvin)
  private val byNitrogen = Math.pow(warmth, -2.5) * 0.1068 * Math.exp(-3352 / kelvin)

  /** what a metre takes from a tone, by ISO 9613-1 */
  def lossDb(hertz: Double): Double = {
    val square = hertz * hertz
    8.686 * square * (byFriction + byOxygen / (oxygen + square / oxygen) + byNitrogen / (nitrogen + square / nitrogen))
  }
}
