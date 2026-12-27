package me.kright.prostor.loading

/** How far a piece of work is, in parts of its own. Whoever does it tells, on any thread and in any order; neither number falls. */
final class WorkProgress(val name: String) {
  private var ready = 0
  private var known = 0

  /** @param total so many as are known by now; more may be found */
  def apply(done: Int, total: Int): Unit = synchronized {
    known = Math.max(known, total)
    ready = Math.min(Math.max(ready, done), known)
  }

  def done: Int = synchronized(ready)

  /** 0 until it is told */
  def total: Int = synchronized(known)

  private[loading] def end(): Unit = apply(Int.MaxValue, 1)
}
