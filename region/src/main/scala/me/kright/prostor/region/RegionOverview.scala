package me.kright.prostor.region


import me.kright.prostor.model.{CellRange, HeightMap}

import scala.collection.immutable.ArraySeq

/** What lies around a region, for who sees it from afar: a few thousand points in all, large things alone and simplified by some 15 m. Nothing of it lies in the cells of the region.
 *
 * @param hole    the cells of the region
 * @param reach   metres on each side of them that this goes to
 * @param heights in the hole and around it, joined so that no step is at its border
 * @param areas   each lies on those before it
 * @param rivers  those too narrow for `waters` */
final class RegionOverview(val hole: CellRange, val reach: Double, val heights: RegionHeights, val areas: ArraySeq[OverviewArea], val waters: ArraySeq[OverviewWater], val roads: ArraySeq[OverviewRoad], val rivers: ArraySeq[OverviewRiver],
                           val homes: OverviewHomes) {
  val west: Double = hole.west - reach
  val north: Double = hole.north - reach
  val east: Double = hole.east + reach
  val south: Double = hole.south + reach
}


object RegionOverview {
  given CanEqual[RegionOverview | Null, Null] = CanEqual.derived
}


/** @param kind one that is seen from afar: `Residential`, `Commercial` and `Industrial` are built up, `Meadow` is any grass, `Park` cemeteries and gardens too */
final case class OverviewArea(shape: GroundShape, kind: AreaKind) {
  def isBuiltUp: Boolean = kind == AreaKind.Residential || kind == AreaKind.Commercial || kind == AreaKind.Industrial
}


final case class OverviewWater(shape: GroundShape, kind: WaterKind)


/** @param width from kerb to kerb, metres */
final case class OverviewRoad(line: GroundLine, kind: StreetKind, width: Double)


final case class OverviewRiver(line: GroundLine, width: Double)


/** How the built-up ground is built, by coarse grids.
 *
 * @param numbers    of houses a hectare: 1 is a village, 10 a dense quarter of small houses
 * @param metres     that most of the houses there are high
 * @param isBareTown towns have no area here, so ground that no area covers has houses too, by `numbers`, which are near 0 where there are none */
final class OverviewHomes(val numbers: HeightMap, val metres: HeightMap, val isBareTown: Boolean) {
  def perHectare(x: Double, z: Double): Double = numbers.height(x, z)

  /** metres */
  def height(x: Double, z: Double): Double = metres.height(x, z)
}
