package me.kright.prostor.engine

/** Steps of one length, for physics, out of frames of any.
 *
 * @param step    seconds
 * @param longest seconds that wait for their steps at most, the rest is lost: steps slower than the time they stand for would run away */
final class FixedStep(val step: Double, longest: Double = 0.25) {
  require(step > 0 && step <= longest, s"a step of $step s, $longest s at most in a frame")

  private var waiting = 0.0

  /** how far the time is from the last step to the next one, 0 to 1: for a [[SteppedPose]] */
  def share: Double = waiting / step

  /** runs `body` for each step that is due
   *
   * @param dt seconds since the last call; 0 on pause */
  inline def advance(dt: Double)(inline body: Unit): Unit = {
    add(dt)
    while (take()) body
  }

  /** the first step of [[advance]], which is inline; then `while (take())` */
  def add(dt: Double): Unit = {
    if (!(dt >= 0)) throw new IllegalArgumentException(s"$dt s since the last call")
    waiting = Math.min(waiting + dt, longest)
  }

  def take(): Boolean = {
    val isDue = waiting >= step
    if (isDue) waiting -= step
    isDue
  }
}
