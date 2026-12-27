package me.kright.prostor.remote

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.scene.SceneNode

import java.util.Locale
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** What stands in the scene. */
private[remote] object NodesTool {
  private val under = RemoteParameter.text("under", "the path of a node: it and what is below it; without it all roots")
  private val depth = RemoteParameter.whole("depth", "how many steps below the first to go, 1 without it", 0, 100)
  private val containing = RemoteParameter.text("containing", "only nodes whose path has these letters, at any depth, small and capital alike")
  private inline val mostLines = 300

  def apply(app: ProstorApp): RemoteTool = RemoteTool("nodes",
    "What stands in the scene: the paths of nodes, where they are in the world in metres (y up), how many parts and nodes they have, and which are hidden. The other tools take these paths, " +
      "or the end of one that is the only such, `wheel_fl` for `car/body/wheel_fl`.",
    ArraySeq(under, depth, containing)) { asked =>
    EngineTools.requireScene(app)
    val path = asked.get(under)
    val roots = path.fold(app.scene.roots)(path => ArraySeq(app.scene.node(path)))
    val letters = asked.get(containing).map(_.toLowerCase(Locale.ROOT))
    val lines = ArrayBuffer[String]()
    var (all, found) = (0, 0)

    /** @return how many nodes there are, with it */
    def walk(node: SceneNode, left: Int): Int = {
      val at = lines.length
      val isShown = letters.fold(left >= 0)(node.toString.toLowerCase(Locale.ROOT).contains(_))
      if (isShown) {
        found += 1
        if (lines.length < mostLines) lines += ""
      }
      val count = 1 + node.children.map(walk(_, left - 1)).sum
      if (isShown && at < mostLines) lines(at) = NodeText.of(node, below = count - 1)
      count
    }

    roots.foreach(root => all += walk(root, asked.get(depth).getOrElse(1)))
    val loading = app.loading.name
    val head = s"${NodeText.counted(roots.length, if (path.isEmpty) "root" else "node")} with ${NodeText.counted(all, "node")} in all" +
      (if (loading == null) "" else s"; still loading: $loading")
    val rest = if (found > lines.length) s"\n${found - lines.length} more: ask with `under` or `containing`"
      else if (letters.isEmpty && found < all) s"\n${all - found} deeper ones are not listed: `depth`, `under` or `containing`"
      else if (letters.nonEmpty && found == 0) "\nNone has these letters"
      else ""
    RemoteAnswer((head +: lines).mkString("\n") + rest)
  }
}
