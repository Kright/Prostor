package me.kright.prostor.scene

import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.prostor.scene.question.{SceneQuestion, ViewTally}

import scala.collection.immutable.ArraySeq

/** Counts on their way from the GPU: [[Scene.count]]. Whoever asks closes it; the counts stay. By the thread that changes the scene. */
final class SceneCounting private[scene](question: SceneQuestion, bucketAt: Int => DrawBucket) extends AutoCloseable {
  private var counts: SceneCounts | Null = null

  /** never waits; null until the GPU has answered */
  def ready: SceneCounts | Null = {
    if (counts == null && question.isReady) counts = counted
    counts
  }

  def await(): SceneCounts = {
    question.await()
    ready.nn
  }

  /** Balls around what is on some display and drawn by none, for it is behind other things: [[Scene.skipsCovered]]. Found anew each time, by all objects; none until it is [[ready]], and not
   * after [[close]]. */
  def covered: ArraySeq[Pga3dSphere] = if (ready == null) ArraySeq.empty else {
    val found = ArraySeq.newBuilder[Pga3dSphere]
    for (placed <- question.parts if !placed.isHidden && placed.isFor(ViewKind.Display); slot <- placed.firstSlot until placed.firstSlot + placed.count) {
      val seen = question.displayViews.filter(_.isSeen(slot))
      if (seen.nonEmpty && !question.shownAt(slot).isNothing && !seen.exists(_.isDrawn(slot))) found += question.ballOf(placed, slot)
    }
    found.result()
  }

  override def close(): Unit = question.close()

  private def counted: SceneCounts = {
    val (hidden, shown) = question.parts.partition(_.isHidden)
    SceneCounts(question.parts.map(_.count).sum, hidden.map(_.count).sum, question.views.map { view =>
      val tally = new ViewTally(question, view, bucketAt)
      shown.foreach(tally.add)
      tally.counts
    })
  }
}
