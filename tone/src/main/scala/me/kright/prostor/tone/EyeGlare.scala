package me.kright.prostor.tone

/** How the eye scatters the light that enters it: the total glare function of the CIE (Vos and van den Berg, CIE 135/1-6, 1999), from the
 * point of light to 90 degrees off it.
 *
 * @param age          years, 0 to 120
 * @param pigmentation 0 for black eyes, 0.5 brown, 1 blue and green, 1.2 light blue, the most there is */
final case class EyeGlare(age: Double = 25, pigmentation: Double = 0.5) derives CanEqual {
  require(age >= 0 && age <= EyeGlare.oldest, s"an eye of $age years, and it is from 0 to ${EyeGlare.oldest}")
  require(pigmentation >= 0 && pigmentation <= EyeGlare.lightest, s"an eye of the pigmentation $pigmentation, and it is from 0 to ${EyeGlare.lightest}")

  private val aged = Math.pow(age / 70, 4)

  /** cd/m² of the veil at `angle` from a source that gives the eye 1 lux */
  def perLux(angle: Double): Double = {
    val degrees = Math.toDegrees(angle)

    def spread(width: Double, power: Double): Double = Math.pow(1 + (degrees / width) * (degrees / width), -power)

    (1 - 0.08 * aged) * (9.2e6 * spread(0.0046, 1.5) + 1.5e5 * spread(0.045, 1.5)) +
      (1 + 1.6 * aged) * (400 * spread(0.1, 1) + 3e-8 * degrees * degrees + pigmentation * (1300 * spread(0.1, 1.5) + 0.8 * spread(0.1, 0.5))) +
      2.5e-3 * pigmentation
  }

  /** the share of the light that falls within `angle` of its source; about 1 in all */
  def shareWithin(angle: Double): Double = {
    val place = Math.clamp((Math.log(angle) - EyeGlare.first) / EyeGlare.step, 0.0, EyeGlare.steps.toDouble)
    val i = Math.min(place.toInt, EyeGlare.steps - 1)
    shares(i) + (shares(i + 1) - shares(i)) * (place - i)
  }

  /** at even steps of the logarithm of the angle */
  private lazy val shares: Array[Double] = (0 until EyeGlare.steps).map { i =>
    val angle = Math.exp(EyeGlare.first + (i + 0.5) * EyeGlare.step)
    perLux(angle) * 2 * Math.PI * Math.sin(angle) * angle * EyeGlare.step
  }.scanLeft(0.0)(_ + _).toArray
}


object EyeGlare {
  inline val oldest = 120.0
  inline val lightest = 1.2

  private inline val steps = 1000
  /** the logarithm of an angle far inside of any pixel */
  private inline val first = -14.0
  private val step = (Math.log(Math.PI / 2) - first) / steps
}
