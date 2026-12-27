package me.kright.prostor.engine

import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.prostor.scene.{SceneCounting, SceneCounts}

import scala.collection.immutable.ArraySeq

/** The scene of an app counted again and again, for as long as somebody asks; nothing waits for the GPU, but for a run that has all at once.
 *
 * @param period seconds of the frames from one count to the next */
private[engine] final class SceneRecount(app: ProstorApp, period: Double) extends AutoCloseable {
  private var asked: SceneCounting | Null = null
  private var askedAt = 0.0
  private var last: SceneCounts | Null = null
  private var lastCovered = ArraySeq.empty[Pga3dSphere]

  /** null until there is an answer */
  def counts: SceneCounts | Null = last

  /** see [[SceneCounting.covered]]; if [[update]] looks for them */
  def covered: ArraySeq[Pga3dSphere] = lastCovered

  /** once a frame, once the app has drawn its scene */
  def update(findsCovered: Boolean = false): Unit = {
    val asked = this.asked
    if (asked == null) {
      if (last == null || app.time - askedAt >= period) {
        askedAt = app.time
        this.asked = app.beginCount()
      }
    } else {
      val ready = if (app.isAtOnce) asked.await() else asked.ready
      if (ready != null) {
        last = ready
        lastCovered = if (findsCovered) asked.covered else ArraySeq.empty
        close()
      }
    }
  }

  /** gives up the count under way; [[update]] begins another */
  override def close(): Unit = {
    val asked = this.asked
    this.asked = null
    if (asked != null) asked.close()
  }
}
