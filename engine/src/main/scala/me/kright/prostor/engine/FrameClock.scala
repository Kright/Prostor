package me.kright.prostor.engine

/** The time given to a frame, for motion that looks even. Frames are shown at an even pace, but the thread wakes a little early or late:
 * so the period is learned, and a frame gets a whole number of periods, pulled gently to the real time. A frame that fits no period, and
 * all of them where the pace is uneven, get the time as measured. So does each frame of a screen with a variable rate, which shows it when it is ready.
 *
 * @param longest seconds: what a stall takes over them is lost for the program */
final class FrameClock(longest: Double = 0.1) {
  require(longest > 0, s"the longest frame of $longest s")

  private var lastNs = 0L
  private var hasBegun = false
  private var current = 0.0
  /** real time that has passed and is not given yet */
  private var lag = 0.0
  /** 0 before the first is measured */
  private var period = 0.0
  /** the frames `period` is learned from */
  private var learned = 0
  /** in a row */
  private var misfits = 0

  /** seconds since the frame before; 0 for the first frame */
  def dt: Double = current

  /** once a frame, after its waits
   *
   * @param isEven whether the screen shows frames at even times */
  def tick(nowNs: Long = System.nanoTime(), isEven: Boolean = true): Unit = {
    val measured = if (hasBegun) (nowNs - lastNs) * 1e-9 else 0.0
    hasBegun = true
    lastNs = nowNs
    lag += measured
    if (lag > longest) {
      current = longest
      lag = 0
    } else {
      current = if (isEven) timeOf(measured) else Math.max(lag, 0.0)
      lag -= current
    }
  }

  private def timeOf(measured: Double): Double = {
    val periods = if (period > 0) Math.max(1L, Math.round(lag / period)) else 1L
    val error = lag - periods * period
    if (period > 0 && periods <= FrameClock.mostPeriods && Math.abs(error) < FrameClock.tolerance * period) {
      misfits = 0
      learned += 1
      // a line fitted to the frames so far; after some 40 of them a loop that forgets
      val k = learned.toDouble
      val time = periods * period + error * Math.max(FrameClock.pull, 2 * (2 * k + 1) / ((k + 1) * (k + 2)))
      period += error / periods * Math.max(FrameClock.pullOfPeriod, 6 / ((k + 1) * (k + 2)))
      time
    } else {
      misfits += 1
      // one frame that came late says nothing of the pace
      if (period == 0 || misfits > 1) {
        period = measured
        learned = 1
      }
      Math.max(lag, 0.0)
    }
  }
}


private object FrameClock {
  /** a share of the period: at 120 Hz it is 2 ms, more than a thread wakes late by */
  private inline val tolerance = 0.25
  private inline val mostPeriods = 4
  private inline val pull = 0.1
  private inline val pullOfPeriod = 0.0025
}
