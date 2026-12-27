package me.kright.prostor.editor

import me.kright.prostor.remote.{RemoteAnswer, RemoteAnswering}

/** Tells how a [[SceneCollector]] has ended, or after some seconds how far it is. */
private[editor] final class CollectedAnswer(collector: SceneCollector) extends RemoteAnswering {
  private val began = System.nanoTime

  override def poll(): RemoteAnswer | Null =
    if (!collector.isGoingOn) {
      if (collector.hasFailed) throw new IllegalStateException(collector.text)
      RemoteAnswer(collector.text)
    } else if (System.nanoTime - began > CollectedAnswer.longestS * 1e9) RemoteAnswer(s"It goes on, ${collector.text}. `collect` with nothing told says how far it is; the owner may stop it")
    else null
}


private object CollectedAnswer {
  private inline val longestS = 10.0
}
