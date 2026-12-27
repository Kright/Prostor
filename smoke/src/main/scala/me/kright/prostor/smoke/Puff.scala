package me.kright.prostor.smoke

import me.kright.gametools.flatarray.FlatDoubleSerializer
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dVector}

/** A soft ball of smoke at a step of its source. Until the next step all of it changes evenly, so it is known at any moment between them.
 *
 * @param velocity of what it is made of: it goes over to that of the air
 * @param motion   of its middle until the next step: `velocity` and what keeps it out of bodies and of the ground
 * @param growth   of its radius, m/s
 * @param amount   its extinction, m²: the density is `amount / (volume radius³) (1 - r²/radius²)²`
 * @param gain     of the amount, m²/s
 * @param rotor    its own axes, in which the detail of it is fixed
 * @param turning  the change of `rotor` in a second
 * @param age      s, below 0 for one that is born after the step
 * @param heat     1 when it is hot; it rises by it
 * @param whole    what it had when it began to give itself to its neighbours; 0 while it does not
 * @param detail   where in the noise its middle is */
private[smoke] final case class Puff(center: Pga3dPoint, velocity: Pga3dVector, motion: Pga3dVector,
                                     radius: Double, growth: Double, amount: Double, gain: Double,
                                     rotor: Pga3dRotor, turning: Pga3dRotor,
                                     age: Double, heat: Double, whole: Double, detail: Pga3dVector) derives CanEqual, FlatDoubleSerializer {
  def after(seconds: Double): Puff = copy(
    center = center + motion * seconds,
    radius = radius + growth * seconds,
    amount = Math.max(amount + gain * seconds, 0),
    rotor = rotor.madd(turning, seconds).normalizedByNorm,
    age = age + seconds)

  /** the depth through its middle, about: under a thousandth nobody sees it */
  def depth: Double = amount / (radius * radius)
}


private[smoke] object Puff {
  /** the integral of `(1 - r²)²` over a ball of 1 m */
  val volume: Double = 32 * Math.PI / 105
}
