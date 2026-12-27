package me.kright.prostor.remote

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.scene.{SceneHit, ScenePick}

import scala.collection.immutable.ArraySeq

/** `app.pick` */
private[remote] object PickTool {
  def apply(app: ProstorApp): RemoteTool = RemoteTool("pick",
    "Which things of the scene are in a pixel of the window, from front to back, with the paths of their nodes for `explain`, then those up to 4 pixels beside it. x and y as for `pixel`.",
    ArraySeq(PixelTool.x, PixelTool.y))({ asked =>
      EngineTools.requireScene(app)
      val (x, y) = (asked(PixelTool.x), asked(PixelTool.y))
      EngineTools.requirePixel(app, x, y)
      new PickAnswering(app.beginPick(x, y))
    })
}


private final class PickAnswering(pick: ScenePick) extends RemoteAnswering {
  override def poll(): RemoteAnswer | Null = {
    val hits = pick.ready
    if (hits == null) null
    else if (hits.isEmpty) RemoteAnswer("No thing of the scene: the sky, or a pass of the program's own, a panel, smoke.")
    else RemoteAnswer(hits.map(textOf).mkString("\n"))
  }

  override def close(): Unit = pick.close()

  private def textOf(hit: SceneHit): String = {
    val stand = if (hit.node.standCount > 1) s", stand ${hit.stand} of ${hit.node.standCount}" else ""
    val beside = if (hit.pixels > 0) s", ${NodeText.number(hit.pixels)} pixels beside" else ""
    s"${hit.node}$stand: mesh ${hit.part.mesh.mesh.name}, material ${hit.part.material.value.name}, at ${NodeText.of(hit.place)}$beside"
  }
}
