package me.kright.prostor.examples.islands

/** What a pilot asks for, each −1 to 1: the nose up, the right wing down, the nose to the right; the throttle and the brakes of the wheels, 0 to 1. */
final case class Stick(pitch: Double, roll: Double, yaw: Double, throttle: Double, brake: Double = 0) {
  /** Where what follows it with some delay is after `dt` seconds, however many frames these are.
   *
   * @param delay seconds in which it comes nearer by 63% */
  def approaching(asked: Stick, dt: Double, delay: Double = 0.07): Stick = {
    val share = 1 - Math.exp(-dt / delay)
    def between(from: Double, to: Double): Double = from + (to - from) * share
    Stick(between(pitch, asked.pitch), between(roll, asked.roll), between(yaw, asked.yaw), between(throttle, asked.throttle), between(brake, asked.brake))
  }
}

object Stick {
  /** in the middle, the engine idle */
  val rest: Stick = Stick(0, 0, 0, 0)
}
