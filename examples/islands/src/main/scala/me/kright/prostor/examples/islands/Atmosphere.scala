package me.kright.prostor.examples.islands

/** Of a day of 27 °C by the sea. */
object Atmosphere {
  private val byTheSea = 1.22
  private val kelvin = 300.0
  private val kelvinLostPerMetre = 0.0065
  private val power = Flight.gravity * 0.0289644 / (8.31447 * kelvinLostPerMetre) - 1

  /** kg/m³ */
  def density(height: Double): Double = byTheSea * Math.pow(1 - kelvinLostPerMetre * height / kelvin, power)
}
