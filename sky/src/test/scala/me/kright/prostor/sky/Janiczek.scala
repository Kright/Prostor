package me.kright.prostor.sky

/** Lux on level ground under a clear sky, by P. M. Janiczek and J. A. DeYoung, Computer Programs for Sun and Moon Illuminance, U.S. Naval
 * Observatory Circular 171, 1987 (in the public domain): the subroutines REFR and ATMOS. */
object Janiczek {
  /** of the sky without the sun and the moon */
  val night: Double = 0.0005
  /** of a moon lit by 97 %, 18° over the horizon: the printed example, without [[night]] */
  val moonAt18: Double = 0.0312

  /** of the sun and the sky it lights */
  def sun(elevationDeg: Double): Double = {
    val seen = if (elevationDeg < -5.0 / 6) elevationDeg
    else elevationDeg + 1 / Math.tan(Math.toRadians(elevationDeg + 8.6 / (elevationDeg + 4.42))) / 60
    val sine = Math.sin(Math.toRadians(seen))
    val x = 753.66156
    val atTop = Math.cos(Math.asin(x * Math.cos(Math.toRadians(seen)) / (x + 1)))
    val airMass = x * (atTop - sine) + atTop
    133_775 * (Math.exp(-0.21 * airMass) * sine + 0.0289 * Math.exp(-0.042 * airMass) * (1 + (seen + 90) * sine / 57.29577951))
  }
}
