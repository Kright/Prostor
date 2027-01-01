package me.kright.prostor.scenery.around

import me.kright.gametools.mathutil.MathUtil.smoothStep
import me.kright.prostor.model.WorldCell
import me.kright.prostor.nature.Noise
import me.kright.prostor.region.{GroundMap, GroundShape, Region, RoofCustom}

import java.util.concurrent.ConcurrentHashMap
import scala.collection.immutable.ArraySeq

/** Fields, meadows and woods by numbers, on hills that rise from the border of the region: where nothing is known. What grows at the border goes on for some hundred metres, and the sea to the horizon. */
final class InventedLand(region: Region) extends LandAround {
  import InventedLand.*
  import region.cells

  private val heights = BorderHeights.of(region)
  private val sea = new SeaBeyond(cells.west, cells.north, cells.east, cells.south, step = 10)((x, z) => isSea(Math.clamp(x, cells.west + 0.5, cells.east - 0.5), Math.clamp(z, cells.north + 0.5, cells.south - 0.5)))
  /** beside a sea nothing lies lower than its shore */
  private val least = if (sea.shapes.isEmpty) Double.NegativeInfinity else 1.0
  private val maps = new ConcurrentHashMap[WorldCell, GroundMap]()

  /** a river that comes to the border is none, it lies higher */
  private def isSea(x: Double, z: Double): Boolean = Math.abs(region.heights.water(x, z)) < 0.05 && region.heights.bed(x, z) < -0.5

  override def height(x: Double, z: Double): Double = if (sea.contains(x, z)) Math.min(heights.height(x, z), -3) else Math.max(heights.height(x, z), least)

  override def fill(map: LandMap): Unit = {
    map.fillAll { (x, z) =>
      val near = fromBorder(x, z)
      if (near == null) use(x, z) else near
    }
    sea.shapes.foreach(map.fill(_, LandUse.Water))
  }

  /** What grows as far within the border as the place is beyond it: so no line shows where the region ends. Null farther off, here sooner and there later. */
  private def fromBorder(x: Double, z: Double): LandUse | Null = {
    val (insideX, insideZ) = (mirrored(x, cells.west, cells.east), mirrored(z, cells.north, cells.south))
    val far = Math.hypot(x - Math.clamp(x, cells.west, cells.east), z - Math.clamp(z, cells.north, cells.south))
    if (far > farthest || far > nearest + (farthest - nearest) * smoothStep(-0.35, 0.35, Noise.octaves(x / 420 + 7, z / 420, 3))) return null
    val block = WorldCell.at(insideX, insideZ, GroundMap.side)
    val use = LandUse.of(maps.computeIfAbsent(block, region.groundMap(_, along = 512)).nn.at(insideX, insideZ))
    if (use == null || !grows(use)) LandUse.Meadow else use
  }

  override def waters(x: Double, z: Double, side: Double): ArraySeq[GroundShape] = sea.within(x, z, side)

  override def water(x: Double, z: Double): Double = if (sea.contains(x, z)) 0 else height(x, z)

  override def isOpenSea(square: WorldCell): Boolean = sea.contains(square)

  override def town(x: Double, z: Double): TownKind = TownKind(perHectare = 7, height = 7, sloping = 1, RoofCustom.usual)

  override def roadAngle(x: Double, z: Double): Double = Double.NaN
}


object InventedLand {
  /** metres from the border to where fields by numbers begin */
  private inline val nearest = 90.0
  private inline val farthest = 700.0

  def use(x: Double, z: Double): LandUse = if (isWood(x, z)) LandUse.Wood else open(x, z)

  /** that has no trees */
  def open(x: Double, z: Double): LandUse = if (Noise.octaves(x / 1900 + 40, z / 1900, 3) > 0.33) LandUse.Meadow else LandUse.Fields

  private def isWood(x: Double, z: Double): Boolean = Noise.octaves(x / 2600 + 3, z / 2600, 4) + 0.12 * Noise.octaves(x / 90, z / 90, 3) > 0.17

  private def grows(use: LandUse): Boolean = use match {
    case LandUse.Wood | LandUse.Yard | LandUse.Grass | LandUse.Grassland | LandUse.Crops | LandUse.Scrub | LandUse.Beach | LandUse.Cliff => true
    case _ => false
  }

  /** within, as far from the border as the place is beyond it */
  private def mirrored(at: Double, from: Double, to: Double): Double = Math.clamp(if (at < from) 2 * from - at else if (at > to) 2 * to - at else at, from + 0.5, to - 0.5)
}
