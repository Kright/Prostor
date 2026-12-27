package me.kright.prostor.light.shadow

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dVector

/** How a light sees a box. The texels of its map are tied to the box, so the shadows of a body on itself stand still while it drives. */
private[light] final class BoxSight {
  /** now, and when the map was drawn */
  val views: FlatArray[BoxView] = FlatArray[BoxView](2)

  /** The texels turn with the box, and when the light turns as little as they can.
   *
   * @param at       the box, at 0
   * @param towardsX the light, a unit vector */
  def turn(at: FlatArray[BoxView], towardsX: Double, towardsY: Double, towardsZ: Double): Unit = {
    // not given to `SunAxes`: what escapes in one branch HotSpot allocates in all
    val towards = Pga3dVector(towardsX, towardsY, towardsZ)
    val box = at(0)
    val was = views(1)
    val along = box.x * was.right.antiDotI(was.x) + box.y * was.right.antiDotI(was.y) + box.z * was.right.antiDotI(was.z)
    val across = along - towards * along.antiDotI(towards)
    val right = if (across.norm > 0.1) across.normalizedByNorm else new SunAxes(Pga3dVector(towardsX, towardsY, towardsZ)).right
    views(0) = BoxView(box.center, box.x, box.y, box.z, box.half, right, Pga3dVector.crossRightHanded(right, towards), towards)
  }

  /** the box stands as it did when the map was drawn */
  def isPlaced: Boolean = views(0).isPlacedAs(views(1))

  def drawNow(): Unit = views(1) = views(0)
}
