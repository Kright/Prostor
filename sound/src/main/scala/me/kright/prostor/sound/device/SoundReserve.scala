package me.kright.prostor.sound.device

import me.kright.prostor.sound.SoundBlock

/** How many blocks wait for the card beyond its period, by how late the thread that mixes has come of late. It knows no clock and no card. */
private[sound] final class SoundReserve {
  import SoundReserve.*

  private var level = least
  /** how often it was a little late in the last second or so */
  private var signs = 0.0
  /** seconds in which fewer blocks would have done */
  private var quiet = 0.0
  private var worst = 0.0

  def blocks: Int = level

  /** seconds: the longest delay since it began to grow, 0 while it is at its least */
  def longest: Double = worst

  /** Each time that the thread looks at the queue.
   *
   * @param seconds since it looked last
   * @param late    seconds of them that nobody has asked for, by the clock or by what the card has taken
   * @return [[blocks]] from now on */
  def next(seconds: Double, late: Double): Int = {
    val passed = if (seconds > 0) seconds else 0.0
    signs = signs * Math.max(0.0, 1 - passed) + (if (late >= sign) 1 else 0)
    val delay = late / SoundBlock.seconds
    val needed = Math.min(most.toDouble, Math.max(if (signs > signsOfLoad) underLoad else least, if (delay >= 1) Math.ceil(1 + 1.5 * delay) else 0)).toInt
    if (needed >= level) {
      level = needed
      quiet = 0
    } else {
      quiet += passed
      if (quiet > patience) {
        level -= 1
        quiet -= 1
      }
    }
    worst = if (level == least) 0 else if (late > worst) late else worst
    level
  }
}


private[sound] object SoundReserve {
  inline val least = 2
  inline val most = 12
  /** before a long delay come many short ones, for the thread waits for its turn on a core: `DESIGN.md`, 6 */
  private inline val underLoad = 5
  private inline val sign = 0.001
  private inline val signsOfLoad = 5.5
  /** seconds before it gives back, and then a block a second */
  private inline val patience = 20
}
