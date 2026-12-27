package me.kright.prostor.editor

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.model.SolidShape
import me.kright.prostor.scene.SceneNode
import me.kright.prostor.scenefile.LayoutThing

import scala.collection.immutable.ArraySeq

/** Where things are, in the world and in the picture. */
private[editor] final class ThingSight(app: ProstorApp, scene: EditedScene, states: ThingStates) {
  /** in the axes of the thing; null for a place or a lamp, and while nothing of a model is there */
  def modelBoxOf(name: String): Pga3dAABB | Null = {
    val thing = scene.standing.layout.thing(name)
    val (model, shape) = (thing.model, thing.shape)
    if (shape != null) SolidShape.boxOf(shape.size)
    else {
      val shown = if (model == null) null else scene.standing.model(model)
      if (shown == null) null else shown.model.box
    }
  }

  /** metres from the place of the thing up to its lowest point, as it stands now; 0 while no model is there */
  def lowestOf(name: String): Double = {
    val box = scene.standing.node(name).box()
    if (box == null || modelBoxOf(name) == null) 0 else box.min.y - scene.standing.node(name).inWorld().pose.origin.y
  }

  /** in the world: around all that is drawn of it, or a metre around its place */
  def boxOf(name: String): Pga3dAABB = {
    val node = scene.standing.node(name)
    val box = node.box()
    if (box != null) box else Pga3dAABB(node.inWorld().pose.origin).expand(ThingSight.half)
  }

  /** around them all, null for none */
  def around(names: Iterable[String]): Pga3dAABB | Null = names.map(boxOf).reduceOption(_.union(_)).orNull

  /** of places and lamps: with the grid of the floor, as all that is over the picture in Blender */
  def areMarksShown: Boolean = app.floorGrid.isShown

  /** What a click there takes: a place or a lamp by its mark, else the first that is seen, neither locked nor one of `without`. null for none. */
  def at(viewpoint: Viewpoint, x: Double, y: Double, without: ArraySeq[String]): String | Null = {
    val marks = scene.standing.layout.things.valuesIterator.filter(thing => areMarksShown && ThingSight.hasMark(thing) && states.isFree(thing.name) && !without.contains(thing.name))
    val marked = marks.map(thing => (thing.name, distance(viewpoint, thing.name, x, y))).filter(_._2 < ThingSight.reach).minByOption(_._2)
    if (marked.isDefined) marked.get._1
    else {
      val hits = app.pick(x, y, nodesOf(states.lockedNames ++ without))
      if (hits.isEmpty) null else hits(0).node.root.name
    }
  }

  /** What is free and whose box touches the rectangle between two corners of the picture, also behind other things. A place or a lamp is its mark. */
  def within(viewpoint: Viewpoint, x0: Double, y0: Double, x1: Double, y1: Double): ArraySeq[String] =
    ArraySeq.from(scene.standing.layout.things.keysIterator).filter { name =>
      states.isFree(name) && (areMarksShown || !ThingSight.hasMark(scene.standing.layout.thing(name))) && {
        val box = modelBoxOf(name)
        val place = scene.standing.node(name).inWorld()
        val corners = if (box == null) ArraySeq(place.pose.origin) else ArraySeq.from(box.vertices).map(place(_))
        PixelTouch.isTouching(corners.flatMap(pixelOf(viewpoint, _)), x0, y0, x1, y1)
      }
    }

  /** Where in the world a thing that is put there would stand: on what is seen in that pixel, else on the ground at zero, else some metres before the eye. */
  def placeAt(viewpoint: Viewpoint, x: Double, y: Double, without: ArraySeq[String]): Pga3dPoint = {
    val hits = app.pick(x, y, nodesOf(without)).filter(_.pixels < 1)
    if (hits.nonEmpty) hits(0).place
    else {
      val camera = viewpoint.groups(0).cameras(0)
      val way = camera.towards(x / app.width, y / app.height)
      val far = if (way.y < 0) -camera.eye.y / way.y else -1.0
      // without perspective the eye of a camera is far behind the one that looks
      camera.eye + way * (if (far > 0 && far - camera.begins < ThingSight.farthest) far else camera.begins + ThingSight.before)
    }
  }

  /** of a point in the picture; none for one behind the eye */
  def pixelOf(viewpoint: Viewpoint, point: Pga3dPoint): Option[(x: Double, y: Double)] = {
    val place = app.onDisplay(viewpoint, point)
    if (place == null) None else Some((x = place.x * app.width, y = place.y * app.height))
  }

  private def distance(viewpoint: Viewpoint, name: String, x: Double, y: Double): Double =
    pixelOf(viewpoint, scene.standing.node(name).inWorld().pose.origin).fold(Double.PositiveInfinity)(at => Math.hypot(at.x - x, at.y - y))

  private def nodesOf(names: Iterable[String]): ArraySeq[SceneNode] = ArraySeq.from(names).distinct.map(scene.standing.node)
}


private object ThingSight {
  /** of a thing without a model */
  private inline val half = 0.5
  /** pixels from its mark */
  private inline val reach = 12.0
  /** metres */
  private inline val farthest = 1000.0
  private inline val before = 10.0

  private def hasMark(thing: LayoutThing): Boolean = thing.isPlace || thing.lamp != null
}
