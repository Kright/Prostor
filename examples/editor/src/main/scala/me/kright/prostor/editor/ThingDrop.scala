package me.kright.prostor.editor

import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.view.{Camera, ViewGroup, Viewpoint}

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Lets things down, or lifts them out, so that their lowest points are on what an eye at the top of each sees straight below. */
private[editor] final class ThingDrop(app: ProstorApp, scene: EditedScene, sight: ThingSight) {
  /** One step of undo. The lower go first, so a lamp comes down with its table.
   *
   * @return what was done, for people */
  def drop(chosen: ChosenThings): String = {
    val upwards = chosen.names.sortBy(sight.boxOf(_).min.y)
    var next = scene.layout
    var count = 0
    for ((name, i) <- upwards.zipWithIndex) {
      val below = heightBelow(name, without = upwards.drop(i))
      if (below.isDefined) {
        val thing = next.thing(name)
        next = next.withThing(thing.copy(at = Pga3dPoint(thing.at.x, ThingDrop.rounded(below.get - sight.lowestOf(name)), thing.at.z)))
        app.scene.move(scene.standing.node(name), next.thing(name).place)
        count += 1
      }
    }
    if (count == 0) s"nothing is below $chosen"
    else {
      scene.put(next, s"drop $chosen")
      if (count == upwards.size) s"$chosen on what is below" else s"$count of $chosen on what is below, below the others is nothing"
    }
  }

  /** of what an eye at the top of the thing sees straight below, none for nothing */
  def heightBelow(name: String, without: ArraySeq[String]): Option[Double] = {
    val box = sight.boxOf(name)
    val eye = Pga3dPoint(box.center.x, box.max.y, box.center.z)
    val camera = Camera(eye, forward = Pga3dVector(0, -1, 0), up = Pga3dVector(0, 0, 1), Pga3dViewWindow.symmetric(ThingDrop.fovY, 1), near = ThingDrop.near)
    val down = Viewpoint(eye, ArraySeq(ViewGroup(ArraySeq(camera), x = 0, y = 0, ThingDrop.pixels, ThingDrop.pixels)))
    val hits = Using.resource(app.scene.pick(down, ThingDrop.pixels / 2, ThingDrop.pixels / 2, without.map(scene.standing.node)))(_.await())
    hits.find(_.pixels < 1).map(_.place.y)
  }
}


private object ThingDrop {
  private inline val fovY = 0.01
  /** metres */
  private inline val near = 0.001
  private inline val pixels = 32

  private def rounded(metres: Double): Double = Math.rint(metres * 1e4) / 1e4 + 0.0
}
