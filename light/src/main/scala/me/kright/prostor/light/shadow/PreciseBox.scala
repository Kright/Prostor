package me.kright.prostor.light.shadow

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dOBB}
import me.kright.gametools.pga3d.{Pga3dPlane, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.light.{ShadowFrustum, given}
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.SceneNode

import scala.collection.immutable.ArraySeq

/** One of [[PreciseBoxes]]: where it is, how fine it is seen, and its maps. They cover the ball around it, so their size does not breathe as it
 * turns.
 *
 * @param mostLamps that have maps of their own in it */
private[light] final class PreciseBox(val number: Int, mostLamps: Int) {
  private var node: SceneNode | Null = null
  private var stand = 0
  /** of its space in the world */
  private val place = FlatArray[Placement](1)
  private var box = Pga3dAABB(Pga3dPoint(0, 0, 0), Pga3dPoint(0, 0, 0))
  /** of `box`, and a half of its size */
  private var middle = Pga3dPoint(0, 0, 0)
  private var half = Pga3dVector.zero
  private var itsPriority = 0

  /** where it is, without a light */
  val at: FlatArray[BoxView] = FlatArray[BoxView](1)
  /** of the ball around it, metres */
  var radius = 0.0
  /** across the ball, if each is a pixel at the nearest place of the box */
  private var texels = 0.0
  /** a share of the view */
  private var size = 0.0
  /** it was among those that may have maps */
  var isRanked = false

  val sun: SunBoxMap = new SunBoxMap(number)
  val lamps: ArraySeq[LampBoxMap] = ArraySeq.tabulate(mostLamps)(i => new LampBoxMap(number * mostLamps + i))

  def ask(node: SceneNode | Null, stand: Int, place: Placement, box: Pga3dAABB, priority: Int): Unit = {
    if (box != this.box) {
      PreciseBox.requireSize(box)
      this.box = box
      middle = box.center
      half = box.halfSize
    }
    this.node = node
    this.stand = stand
    if (node == null) this.place(0) = place
    itsPriority = priority
  }

  /** finds where it is now
   *
   * @param pixelAngle  radians
   * @param finestTexel metres */
  def follow(eye: Pga3dPoint, pixelAngle: Double, finestTexel: Double): Unit = {
    val node = this.node
    if (node != null) node.writeInWorld(place, 0, stand)
    put()
    val distance = distanceTo(eye)
    texels = 2 * radius / Math.max(pixelAngle * distance, finestTexel)
    size = radius / Math.max(distance, radius) * (if (isRanked) 1.25 else 1)
  }

  def isBefore(other: PreciseBox): Boolean = if (itsPriority == other.itsPriority) size > other.size else itsPriority > other.itsPriority

  /** of the map it would have if there were room
   *
   * @param had  the side of the one it has: a map a little too fine stays, or it would change to and fro
   * @param most texels */
  def sideOf(had: Int, most: Int): Int = {
    val isGood = texels <= had && texels > 0.4 * had
    if (isGood) had else Math.clamp(2L * Integer.highestOneBit(Math.ceil(texels).toInt - 1), ShadowTile.leastSide, most)
  }

  /** the box itself, with the largest of its maps */
  def frustum: ShadowFrustum = {
    val view = at(0)
    val side = Math.max(sun.tileSide, lamps.iterator.filter(_.isChosen).map(_.map.side).maxOption.getOrElse(0))
    val inWorld = Pga3dOBB(Pga3dTranslator.addVector(view.center.toVectorUnsafe).geometric(place(0).pose.bulk), view.half)
    ShadowFrustum(if (node == null) s"precise box $number" else s"precise box of $node", view.center, side, ArraySeq.from(inWorld.vertices))
  }

  inline def row(origin: Pga3dPoint): BoxRow = {
    val view = at(0)
    val from = origin - view.center
    BoxRow(PreciseBox.planeOf(view.x, 1, from, 0), PreciseBox.planeOf(view.y, 1, from, 0), PreciseBox.planeOf(view.z, 1, from, 0), view.half)
  }

  private def put(): Unit = {
    val space = place(0)
    at(0) = BoxView(space(middle), space.pose.axisX, space.pose.axisY, space.pose.axisZ, half * space.scale,
      right = Pga3dVector.zero, down = Pga3dVector.zero, towards = Pga3dVector.zero)
    radius = half.norm * space.scale
  }

  /** from the box to a place */
  private def distanceTo(place: Pga3dPoint): Double = {
    val view = at(0)
    val to = place - view.center
    Pga3dAABB(Pga3dPoint.center - view.half, Pga3dPoint.center + view.half).distanceTo(Pga3dPoint(to.antiDotI(view.x), to.antiDotI(view.y), to.antiDotI(view.z)))
  }
}


private[light] object PreciseBox {
  def requireSize(box: Pga3dAABB): Unit = require(box.halfSize.norm > 0, s"a precise box without a size: $box")

  /** the way along `axis` from a place that is `from` the origin of the frame */
  inline def planeOf(axis: Pga3dVector, scale: Double, from: Pga3dVector, shift: Double): Pga3dPlane =
    Pga3dPlane(axis.x * scale, axis.y * scale, axis.z * scale, scale * axis.antiDotI(from) + shift)
}
