package me.kright.prostor.remote

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.scene.SceneCounting

/** `app.counts` */
private[remote] object CountsTool {
  def apply(app: ProstorApp): RemoteTool = RemoteTool("counts",
    "How much the scene draws in the window: objects, draws and triangles by display, mirror, material, mesh and version, the dearest first, and what is not drawn and why. Ask it when a frame is slow " +
      "and `frame` says that passes of the scene take the time, or when a mirror shows nothing.")({ _ =>
      EngineTools.requireScene(app)
      new CountsAnswering(app.beginCount())
    })
}


private final class CountsAnswering(counting: SceneCounting) extends RemoteAnswering {
  override def poll(): RemoteAnswer | Null = {
    val counts = counting.ready
    if (counts == null) null else RemoteAnswer(counts.toString)
  }

  override def close(): Unit = counting.close()
}
