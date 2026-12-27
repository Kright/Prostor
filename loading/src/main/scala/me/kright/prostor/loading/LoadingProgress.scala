package me.kright.prostor.loading

import scala.collection.mutable.ArrayBuffer

/** How far all is that is made and loaded beside a loop, counted since nothing was: from then on no number falls. The thread of the loop. */
final class LoadingProgress {
  private val going = ArrayBuffer[WorkProgress]()
  private var endedWorks = 0
  private var endedParts = 0
  private var ready = 0
  private var known = 0
  private var reached = 1.0

  def isGoingOn: Boolean = !going.isEmpty

  /** what was begun first of all that is not ready; null if all is */
  def name: String | Null = if (going.isEmpty) null else going(0).name

  /** in parts: a model, each of its images and of its meshes, what a work has told */
  def done: Int = ready

  def total: Int = known

  /** From 0 to 1, for a bar. What has not told its parts is taken for as many as the others have on average, so it runs more evenly than [[done]] of
   * [[total]]. */
  def share: Double = reached

  private[loading] def begin(name: String): WorkProgress = {
    if (going.isEmpty) {
      endedWorks = 0
      endedParts = 0
      ready = 0
      known = 0
      reached = 0
    }
    val work = new WorkProgress(name)
    going += work
    update()
    work
  }

  private[loading] def end(work: WorkProgress): Unit = {
    going -= work
    work.end()
    endedWorks += 1
    endedParts += work.total
    update()
  }

  /** once a frame */
  private[loading] def update(): Unit = {
    var (done, told, silent) = (endedParts, endedParts, 0)
    var i = 0
    while (i < going.length) {
      val total = going(i).total
      if (total == 0) silent += 1
      told += total
      done += going(i).done
      i += 1
    }
    val tellers = endedWorks + going.length - silent
    val average = if (tellers == 0) 1.0 else Math.max(1.0, told.toDouble / tellers)
    ready = Math.max(ready, done)
    known = Math.max(known, told + silent)
    reached = if (going.isEmpty) 1.0 else Math.max(reached, done / (told + silent * average))
  }
}
