package me.kright.prostor.scenery.around

import me.kright.gametools.flatarray.FlatBuffer
import me.kright.gametools.mathutil.MathUtil.smoothStep
import me.kright.prostor.nature.Noise
import me.kright.prostor.region.{Building, GroundPoint}

import scala.collection.immutable.ArraySeq

/** Where trees stand in a square of the land: in yards and gardens, close together in the groves of a park. In a large square, which is far, they are fewer and larger, and those of the yards are left out.
 *
 * @param x and z of its corner, metres */
final class LandPlanting(map: LandMap, quarters: LandQuarters, houses: ArraySeq[Building], x: Double, z: Double, side: Double) {
  /** times the size of a true crown */
  val grown: Double = Math.max(1, side / LandPlanting.fine)

  lazy val trees: FlatBuffer[GroundPoint] = {
    val taken = new LandMap(x, z, step = 4, Math.ceil(side / 4).toInt + 1, Math.ceil(side / 4).toInt + 1)
    for (house <- houses) taken.fill(house.shape, LandUse.Works)

    def isFree(atX: Double, atZ: Double): Boolean = Seq(-2.5, 2.5).forall(dx => Seq(-2.5, 2.5).forall(dz => taken.at(atX + dx, atZ + dz) != LandUse.Works))

    /** 0 to 1 */
    def share(atX: Double, atZ: Double): Double = map.at(atX, atZ) match {
      case LandUse.Lawn => if (Noise.octaves(atX / 170, atZ / 170, 3) > -0.1) 0.9 else 0.12
      case LandUse.Meadow | LandUse.Grassland | LandUse.Grass => if (Noise.octaves(atX / 130, atZ / 130, 3) > 0.35) 0.6 else 0.01
      case LandUse.Yard => 0.2 + 0.6 * smoothStep(-0.3, 0.3, Noise.octaves(atX / 60, atZ / 60, 2))
      case LandUse.Town if grown == 1 =>
        val quarter = quarters.at(atX, atZ)
        val toStreet = quarter.homes.toStreet(quarter.along(atX, atZ), quarter.aside(atX, atZ))
        if (toStreet < quarter.homes.street * 0.45) 0 else if (quarter.isClosed) 0.4 else 0.45
      case _ => 0
    }

    val found = FlatBuffer[GroundPoint]()
    val space = LandPlanting.space * grown
    for (row <- 0 until (side / space).toInt; column <- 0 until (side / space).toInt) {
      val seed = LandParcels.hash(LandParcels.hash(Math.floor(x).toInt + column, Math.floor(z).toInt + row), 41)
      val (atX, atZ) = (x + (column + LandParcels.share(seed, 1)) * space, z + (row + LandParcels.share(seed, 2)) * space)
      if (LandParcels.share(seed, 3) < share(atX, atZ) && isFree(atX, atZ)) found += GroundPoint(atX, atZ)
    }
    found
  }
}


object LandPlanting {
  /** metres along a side of a square: in larger ones trees grow */
  private inline val fine = 1000.0
  /** metres along a side: in larger ones a tree is less than a pixel */
  inline val farthest = 2000.0
  /** metres from a tree to the next */
  private inline val space = 12.0
}
