package me.kright.prostor.scene.gpu

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator}
import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.{SceneNode, given}

/** The ball around a node whose children are versions of one thing: the distance of all of them is measured to it. It takes a slot for each stand, as an object that is never drawn: so it moves as objects do,
 * and all versions read the same bits.
 *
 * @param node of a [[NodeLod]] whose `childrenAreVersions` */
private[scene] final class VersionsBall(val node: SceneNode, val firstSlot: Int) {
  /** in the space of `node`; not a number before the first [[fit]] */
  private val fitted = FlatArray[Pga3dSphere](1)
  fitted(0) = Pga3dSphere(Pga3dPoint(0, 0, 0), Double.NaN)
  /** something below `node` has moved in it, or others are there */
  var isStale = true
  /** of the first stand: of all that is drawn below `node` */
  private var slots = new Array[Int](0)
  private var spheres = FlatArray[Pga3dSphere](0)
  /** of the node in the world, then of the world in the node */
  private val places = FlatArray[Placement](1)

  /** in the space of `node` */
  def sphere: Pga3dSphere = fitted(0)

  def isFitted: Boolean = !fitted(0).r.isNaN

  /** others are below `node` now */
  def relist(): Unit = {
    slots = node.placedAt(0).flatMap(placed => placed.firstSlot until placed.firstSlot + placed.count).toArray
    spheres = FlatArray[Pga3dSphere](slots.length)
    isStale = true
  }

  /** Around the first stand, for the others are like it. A part of the node moves in it each frame, so nothing is allocated: what a loop carries is numbers.
   *
   * @return whether it is another one now */
  def fit(objects: ObjectTable): Boolean = {
    isStale = false
    readSpheres(objects)

    var (minX, minY, minZ) = (Double.PositiveInfinity, Double.PositiveInfinity, Double.PositiveInfinity)
    var (maxX, maxY, maxZ) = (Double.NegativeInfinity, Double.NegativeInfinity, Double.NegativeInfinity)
    for (i <- FastRange(slots.length)) {
      val ball = spheres(i)
      minX = Math.min(minX, ball.center.x - ball.r)
      minY = Math.min(minY, ball.center.y - ball.r)
      minZ = Math.min(minZ, ball.center.z - ball.r)
      maxX = Math.max(maxX, ball.center.x + ball.r)
      maxY = Math.max(maxY, ball.center.y + ball.r)
      maxZ = Math.max(maxZ, ball.center.z + ball.r)
    }
    val isEmpty = slots.length == 0
    val x = if (isEmpty) 0.0 else (minX + maxX) / 2
    val y = if (isEmpty) 0.0 else (minY + maxY) / 2
    val z = if (isEmpty) 0.0 else (minZ + maxZ) / 2
    var r = 0.0
    for (i <- FastRange(slots.length)) {
      val ball = spheres(i)
      r = Math.max(r, (ball.center - Pga3dPoint(x, y, z)).norm + ball.r)
    }
    val before = fitted(0)
    val isOther = before.center.x != x || before.center.y != y || before.center.z != z || before.r != r
    if (isOther) fitted(0) = Pga3dSphere(Pga3dPoint(x, y, z), r)
    isOther
  }

  private def readSpheres(objects: ObjectTable): Unit = {
    node.writeInWorld(places, 0)
    places(0) = {
      val world = places(0)
      val rotor = world.pose.bulk.reverse
      Placement(Pga3dTranslator.addVector(rotor.sandwich(world.pose.origin.toVectorUnsafe) / -world.scale).geometric(rotor), 1 / world.scale)
    }
    for (i <- FastRange(slots.length)) spheres(i) = places(0).around(objects.sphere(slots(i)))
  }
}


private[scene] object VersionsBall {
  given CanEqual[VersionsBall | Null, Null] = CanEqual.derived
}
