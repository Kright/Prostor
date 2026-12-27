package me.kright.prostor.editor

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.remote.{RemoteAnswer, RemoteAnswering}

/** Is told when the picture has the change: models and shapes come some frames after their lines. What takes longer than some seconds is not awaited. */
private[editor] final class ShownAnswer(app: ProstorApp, text: () => String) extends RemoteAnswering {
  private val began = System.nanoTime
  private var turns = 0

  override def poll(): RemoteAnswer | Null = {
    turns += 1
    if (turns < 2) null
    else if (!app.loading.isGoingOn) RemoteAnswer(text())
    else if (System.nanoTime - began > ShownAnswer.longestS * 1e9) RemoteAnswer(s"${text()}\nIt is still loading, \"${app.loading.name}\": until then magenta boxes stand there")
    else null
  }
}


private object ShownAnswer {
  private inline val longestS = 10.0
}
