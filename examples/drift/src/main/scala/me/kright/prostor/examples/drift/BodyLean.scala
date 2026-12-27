package me.kright.prostor.examples.drift

/** How a car leans on its springs: its nose goes down by the brake, and in a turn it leans out of it. It is for the eye alone, the wheels know nothing of it. */
final class BodyLean {
  /** radians, as `LoadedModel.turn` takes them */
  private var toFront, toRight = 0.0
  private var frontSpeed, rightSpeed = 0.0

  def forwards: Double = toFront

  def clockwise: Double = toRight

  /** @param ahead m/s², how the car speeds up
   * @param left  m/s², how it is pushed to its left */
  def step(ahead: Double, left: Double, dt: Double): Unit = {
    frontSpeed += (BodyLean.pull(-ahead * BodyLean.pitched, toFront) - BodyLean.damping * frontSpeed) * dt
    rightSpeed += (BodyLean.pull(left * BodyLean.rolled, toRight) - BodyLean.damping * rightSpeed) * dt
    toFront += frontSpeed * dt
    toRight += rightSpeed * dt
  }
}


private object BodyLean {
  /** radians by 1 m/s² */
  private inline val pitched = 0.0035
  private inline val rolled = 0.0055
  /** 1/s², it swings one and a half times a second */
  private inline val stiffness = 90.0
  /** 1/s, so that a swing is seen once */
  private inline val damping = 8.0

  private def pull(rest: Double, lean: Double): Double = (rest - lean) * stiffness
}
