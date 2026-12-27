package me.kright.prostor.engine

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.scene.{CountText, SceneExplanation, SceneHit, SceneNode, ScreenPixel, ViewVerdict}

import scala.collection.immutable.ArraySeq

/** what lies before a thing that nobody sees */
private[engine] object CoveringThings {
  private inline val mostNamed = 2

  /** @param stand of the root of the thing
   * @param hitsAt from front to back */
  def notesOf(found: SceneExplanation, stand: Int, eye: Pga3dPoint, hitsAt: ScreenPixel => ArraySeq[SceneHit]): ArraySeq[String] = {
    val covered = for (part <- found.parts; view <- part.views; pixel <- Option(view.pixel) if view.verdict == ViewVerdict.Covered) yield (part = part, pixel = pixel)
    if (found.isSeen || covered.isEmpty) ArraySeq.empty
    else {
      val (part, pixel) = covered.head
      val before = hitsAt(pixel).takeWhile(hit => !(hit.stand == stand && hit.node.isWithin(found.node)))
        .filter(hit => hit.pixels == 0 && (hit.place - eye).norm < part.distance)
      before.distinctBy(hit => (node = hit.node, stand = hit.stand)).take(mostNamed).map(hit => noteOf(found.box.nn, hit.node, hit.node.box(hit.stand).nn))
    }
  }

  private def noteOf(box: Pga3dAABB, covering: SceneNode, around: Pga3dAABB): String = {
    val middle = box.center
    val isUnder = box.max.y < around.max.y && middle.x > around.min.x && middle.x < around.max.x && middle.z > around.min.z && middle.z < around.max.z
    if (isUnder) s"$covering covers it: it is in that or under it, its top is ${CountText.metres(around.max.y - box.max.y)} lower"
    else s"$covering is before it"
  }
}
