package me.kright.prostor.engine

import java.util.concurrent.locks.LockSupport

/** Holds a loop back: no frame begins sooner than some time after the one before. A frame that was late is not made up for, so two never come closer than
 * that. */
final class FrameLimit {
  private var lastNs = 0L
  private var hasBegun = false

  /** once a frame, after its other waits and before the input is read
   *
   * @param leastNs since the last call returned; 0 for no wait */
  def await(leastNs: Long): Unit = {
    var now = System.nanoTime()
    while (hasBegun && now - lastNs < leastNs) {
      LockSupport.parkNanos(leastNs - (now - lastNs))
      now = System.nanoTime()
    }
    hasBegun = true
    lastNs = now
  }
}


object FrameLimit {
  /** A screen with a variable rate shows a frame when it is ready only if the last one has stood for the shortest time it can. So that long and a little more:
   * at 60 Hz it makes 59 frames a second, at 144 it makes 138.5. */
  private inline val marginNs = 278_000L

  /** the time of a frame that `settings` ask for
   *
   * @param refreshHz the highest rate of the screen, 0 if nobody knows */
  def leastNs(settings: AppSettings, refreshHz: Int): Long = {
    val byProgram = if (settings.rateLimit > 0) Math.round(1e9 / settings.rateLimit) else 0L
    val byScreen = if (settings.variableRate && refreshHz > 0) 1_000_000_000L / refreshHz + marginNs else 0L
    Math.max(byProgram, byScreen)
  }
}
