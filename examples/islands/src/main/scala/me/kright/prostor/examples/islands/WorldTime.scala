package me.kright.prostor.examples.islands

/** The time of all that moves in the world, of which each thing there takes its own: it may stand or go at another pace, while who looks goes on. */
final class WorldTime {
  var isPaused = false
  private var doublings = 0
  private var passed, last, lastReal = 0.0

  /** how many of its seconds go by in one of ours */
  def pace: Double = Math.pow(2, doublings)

  def seconds: Double = passed

  /** seconds since the frame before; 0 in a pause */
  def dt: Double = last

  /** seconds of ours since the frame before, at any pace; 0 in a pause */
  def realDt: Double = lastReal

  def faster(): Unit = doublings = Math.min(doublings + 1, WorldTime.mostDoublings)

  def slower(): Unit = doublings = Math.max(doublings - 1, -WorldTime.mostDoublings)

  /** once a frame */
  def advance(realDt: Double): Unit = {
    lastReal = if (isPaused) 0 else realDt
    last = lastReal * pace
    passed += last
  }
}


private object WorldTime {
  private inline val mostDoublings = 3
}
