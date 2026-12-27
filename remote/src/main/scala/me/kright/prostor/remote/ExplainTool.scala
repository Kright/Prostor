package me.kright.prostor.remote

import me.kright.prostor.engine.ProstorApp

import scala.collection.immutable.ArraySeq

/** `app.explain` */
private[remote] object ExplainTool {
  private val node = RemoteParameter.text("node", "its path, of `nodes` or `pick`", isRequired = true)
  private val stand = RemoteParameter.whole("stand", "which of its places, from 0, where one tree stands at many", 0, Int.MaxValue)

  def apply(app: ProstorApp): RemoteTool = RemoteTool("explain",
    "Why a thing of the scene is seen in the window or is not: hidden, beside the picture and by how many metres, too far by its settings, covered by which other things, facing away; how large it is in " +
      "metres and in pixels, which version of its mesh is drawn and what chose it, whether it casts a shadow, what of its file was left out. **Ask it first when a thing is missing.** Of light it tells only what the lamps at " +
      "the node and below it give, in candela and in lux at 3 m: a street by night has 10 lx, a room 200. For a thing that is seen by it and is not in the picture ask `pixel` and `picture`.",
    ArraySeq(node, stand))(asked => RemoteAnswer(app.explain(EngineTools.nodeOf(app, asked(node)), asked.get(stand).getOrElse(0)).toString))
}
