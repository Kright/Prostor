package me.kright.prostor.scenery.around

import me.kright.prostor.model.WorldCell
import me.kright.prostor.region.{GeoPoint, GroundShape, Region, RoofCustom}

import scala.collection.immutable.ArraySeq

/** The land around a region: what it is there and how high. Any thread asks. */
trait LandAround {
  def height(x: Double, z: Double): Double

  /** Writes into all points of the map what is there. */
  def fill(map: LandMap): Unit

  /** lakes and rivers that touch a square, uncut */
  def waters(x: Double, z: Double, side: Double): ArraySeq[GroundShape]

  /** the level of the water nearest to a place */
  def water(x: Double, z: Double): Double

  /** the ground, or the water where it is higher */
  def seen(x: Double, z: Double): Double = Math.max(height(x, z), water(x, z))

  /** whether a square is nothing but the sea */
  def isOpenSea(square: WorldCell): Boolean = false

  /** how towns are built around a place */
  def town(x: Double, z: Double): TownKind

  /** the way of the nearest road, radians from +x to +z; NaN where none is near */
  def roadAngle(x: Double, z: Double): Double
}


object LandAround {
  /** as the region knows it, or an invented one; it takes some tenths of a second */
  def of(region: Region): LandAround = {
    val cells = region.cells
    // one square tells of all that is known
    val known = region.overview(WorldCell.at((cells.west + cells.east) / 2, (cells.north + cells.south) / 2, cells.side))
    if (known == null) new InventedLand(region) else new KnownLand(region, known)
  }
}


/** @param perHectare houses
 * @param height     of most of them, metres
 * @param sloping    the share of roofs that slope, 0 to 1
 * @param roofs      those that slope, and of what a flat one is
 * @param place      where on the globe, null for nowhere */
final case class TownKind(perHectare: Double, height: Double, sloping: Double, roofs: RoofCustom, place: GeoPoint | Null = null) derives CanEqual
