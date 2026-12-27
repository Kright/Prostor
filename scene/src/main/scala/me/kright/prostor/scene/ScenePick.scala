package me.kright.prostor.scene

import me.kright.prostor.scene.question.PickAnswer

import scala.collection.immutable.ArraySeq

/** What is under a pixel, on its way from the GPU: [[Scene.pick]]. Whoever asks closes it; the hits stay. By the thread that changes the scene.
 *
 * @param answer null where there is nothing to ask about */
final class ScenePick private[scene](answer: PickAnswer | Null) extends AutoCloseable {
  private var hits: ArraySeq[SceneHit] | Null = if (answer == null) ArraySeq.empty else null
  private var isClosed = false

  /** Those in the pixel from front to back, then those beside it, the nearest first; empty for the sky. It never waits: null until the GPU has answered. */
  def ready: ArraySeq[SceneHit] | Null = {
    if (hits == null && !isClosed && answer.nn.isReady) hits = answer.nn.hits
    hits
  }

  def await(): ArraySeq[SceneHit] = {
    if (hits == null) {
      if (isClosed) throw new IllegalStateException("a pick is awaited that was closed before its answer")
      answer.nn.await()
    }
    ready.nn
  }

  override def close(): Unit = if (!isClosed) {
    isClosed = true
    if (answer != null) answer.giveBack()
  }
}


object ScenePick {
  /** an answer without a question: there is nothing */
  def empty: ScenePick = new ScenePick(null)
}
