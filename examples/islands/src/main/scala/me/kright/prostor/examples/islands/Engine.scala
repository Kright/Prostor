package me.kright.prostor.examples.islands

/** One that gives its whole power at any speed.
 *
 * @param power      watts
 * @param leastSpeed m/s, under it the thrust grows no more */
final class Engine(power: Double, leastSpeed: Double) {
  /** newtons
   *
   * @param speed ahead, m/s */
  def thrust(throttle: Double, speed: Double): Double = throttle * power / Math.max(leastSpeed, speed)
}
