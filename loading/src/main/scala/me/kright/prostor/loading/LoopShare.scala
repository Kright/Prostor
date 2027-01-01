package me.kright.prostor.loading

/** The time that something may take of a frame: one step goes on in any case, however long it takes, the others while there is some left. */
private[loading] final class LoopShare(isEndless: Boolean) {
  private var untilNs = 0L
  private var isFirst = true
  /** something had to be left for the next frame */
  var wasCut = false

  def begin(seconds: Double): Unit = {
    untilNs = System.nanoTime() + (seconds * 1e9).toLong
    isFirst = true
    wasCut = false
  }

  /** asked before each step */
  def goesOn(): Boolean = {
    val goes = isEndless || isFirst || System.nanoTime() - untilNs < 0
    isFirst = false
    if (!goes) wasCut = true
    goes
  }
}
