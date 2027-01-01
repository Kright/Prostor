package me.kright.prostor.region.site

import me.kright.prostor.model.Placement
import me.kright.prostor.region.surface.CellGround
import me.kright.prostor.region.{GroundPlan, GroundPoint, RegionCell, Street}

import scala.collection.mutable

/** A cell where things are to be put: what the map has there, the ground under it, and what is still free.
 *
 * @param step of [[GroundUse]] */
final class CellSite(val plan: RegionCell, step: Double = 0.5) {
  val use: GroundUse = new GroundUse(plan, step)

  /** streets for cars that go through a node, by its number */
  private lazy val meeting: mutable.LongMap[Int] = {
    val counts = mutable.LongMap.empty[Int]
    for (street <- plan.streets if street.kind.isForCars; node <- street.nodes) counts(node) = counts.getOrElse(node, 0) + 1
    counts
  }

  def isJunction(node: Long): Boolean = meeting.getOrElse(node, 0) > 1

  def contains(place: GroundPoint): Boolean = plan.contains(place)

  /** upright */
  def standing(place: GroundPoint, yaw: Double, scale: Double = 1, sunk: Double = 0): Placement =
    Placement.at(place.x, plan.heights.land(place.x, place.z) - sunk, place.z, yaw, scale)

  /** as the ground leans
   *
   * @param sunk metres under the ground: [[CellGround.kerb]] on a carriageway */
  def lying(place: GroundPoint, ahead: GroundPoint, scale: Double, sunk: Double): Placement = {
    def height(at: GroundPoint): Double = plan.heights.land(at.x, at.z)
    val aside = ahead.right
    val rise = (height(place + ahead * 1.4) - height(place - ahead * 1.4)) / 2.8
    val lean = (height(place + aside * 0.8) - height(place - aside * 0.8)) / 1.6
    Placement.at(place.x, height(place) - sunk, place.z, yaw = CellSite.yawOf(ahead), scale = scale, pitch = Math.atan(rise), bank = -Math.atan(lean))
  }

  /** the nearest free place within a few metres, null for none */
  def freeNear(place: GroundPoint, radius: Double, toHouse: Double, within: Double = 4): GroundPoint | Null = {
    if (use.isFree(place, radius, toHouse)) return place
    var found: GroundPoint | Null = null
    var i = 0
    while (found == null && i < 24 * within) {
      val far = 0.5 * (i / 12 + 1)
      val angle = Math.PI * (i % 12 + far) / 6
      val at = place + GroundPoint(Math.sin(angle), Math.cos(angle)) * far
      if (use.isFree(at, radius, toHouse)) found = at
      i += 1
    }
    found
  }

  /** the nearest of the streets, for what looks at one; null if none is so near */
  def streetNear(place: GroundPoint, within: Double, isWanted: Street => Boolean): (street: Street, at: GroundPoint, way: GroundPoint) | Null = {
    var best: (street: Street, at: GroundPoint, way: GroundPoint) | Null = null
    var far = within
    for (street <- plan.streets if isWanted(street) && !street.isTunnel) {
      val near = AlongLine.nearest(street.line, place)
      if (near.metres < far) {
        far = near.metres
        best = (street = street, at = near.at, way = near.way)
      }
    }
    best
  }
}


object CellSite {
  def yawOf(way: GroundPoint): Double = Math.atan2(-way.x, way.z)

  /** the other way round */
  def wayOf(yaw: Double): GroundPoint = GroundPoint(-Math.sin(yaw), Math.cos(yaw))

  /** how much lower the wheels are than the ground beside */
  def sunk(street: Street): Double = if (GroundPlan.isRoad(street) && CellGround.hasKerb(street.surface)) CellGround.kerb else 0
}
