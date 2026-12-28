package me.kright.prostor.examples.islands

/** How fast the engine turns, with the propeller on its shaft, and what the blades bear: for the ear alone, [[Engine]] gives its power at any speed. */
final class Shaft {
  private var turning = Shaft.idling
  private var pulling = 0.0

  /** in a minute */
  def turns: Double = turning

  /** of the blades, about 1 at the start of a take-off */
  def load: Double = pulling

  /** @param speed m/s, of the plane: the air helps to turn the propeller */
  def step(throttle: Double, speed: Double, dt: Double): Unit = {
    val wanted = Shaft.idling + 1400 * Math.sqrt(throttle) + 3 * speed
    turning += (wanted - turning) * (1 - Math.exp(-dt / (if (wanted > turning) 0.5 else 0.8)))
    val borne = (0.1 + 0.9 * throttle) * Math.max(0.2, 1.1 - speed / 250)
    pulling += (borne - pulling) * (1 - Math.exp(-6 * dt))
  }

  /** the blades have hit something */
  def halt(dt: Double): Unit = {
    turning *= Math.exp(-12 * dt)
    pulling *= Math.exp(-12 * dt)
  }

  def beginAnew(throttle: Double, speed: Double): Unit = {
    turning = Shaft.idling
    step(throttle, speed, dt = 60)
  }
}


object Shaft {
  /** in a minute */
  val idling = 550.0
  /** the most it comes to in level flight */
  val most = 2300.0
}
