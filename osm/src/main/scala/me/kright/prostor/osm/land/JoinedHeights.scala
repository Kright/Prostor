package me.kright.prostor.osm.land

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.model.CellRange
import me.kright.prostor.region.*

/** Fine heights in the cells of a place and coarse ones far around, the one going over into the other without a step.
 *
 * @param near as far beyond the cells as [[RegionHeights.margin]] */
private[osm] final class JoinedHeights(cells: CellRange, near: RegionHeights, far: RegionHeights) extends RegionHeights {
  override def bed(x: Double, z: Double): Double = joined(x, z, near.bed, far.bed)

  override def bedNormal(x: Double, z: Double): Pga3dVector = {
    val share = shareOfFar(x, z)
    if (share >= 1) far.bedNormal(x, z) else if (share <= 0) near.bedNormal(x, z) else (near.bedNormal(x, z) * (1 - share) + far.bedNormal(x, z) * share).normalizedByNorm
  }

  override def land(x: Double, z: Double): Double = joined(x, z, near.land, far.land)

  override def water(x: Double, z: Double): Double = joined(x, z, near.water, far.water)

  override val waterLevel: Double =
    if (near.waterLevel == Double.NegativeInfinity) far.waterLevel else if (far.waterLevel == Double.NegativeInfinity) near.waterLevel else Math.min(near.waterLevel, far.waterLevel)

  private inline def joined(x: Double, z: Double, inline near: (Double, Double) => Double, inline far: (Double, Double) => Double): Double = {
    val share = shareOfFar(x, z)
    if (share >= 1) far(x, z) else if (share <= 0) near(x, z) else near(x, z) * (1 - share) + far(x, z) * share
  }

  private def shareOfFar(x: Double, z: Double): Double =
    Math.max(Math.max(cells.west - x, x - cells.east), Math.max(cells.north - z, z - cells.south)) / RegionHeights.margin
}
