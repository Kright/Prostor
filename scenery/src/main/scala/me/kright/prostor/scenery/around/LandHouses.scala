package me.kright.prostor.scenery.around

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq

/** Houses for the towns of a square of the land around, one a lot, as the map would tell them: so they are built and lit as those of the city.
 *
 * @param map  of the ground: a house stands where all its corners are in the town
 * @param heights of the ground they stand on
 * @param x    of the west border, z of the north one, metres
 * @param kept the share of the houses that are there, 0 to 1; the fewer, the larger they are */
final class LandHouses(quarters: LandQuarters, map: LandMap, heights: RegionHeights, x: Double, z: Double, side: Double, kept: Double) {
  private val houses = ArraySeq.newBuilder[Building]
  private var place: GeoPoint | Null = null

  for (quarter <- quarters.within(x, z, side)) {
    place = quarter.town.place
    if (map.has(LandUse.Town)) build(quarter, quarter.homes, LandUse.Town)
    if (map.has(LandUse.Works)) build(quarter, quarter.works, LandUse.Works)
  }

  val plan: RegionCell = RegionCell(RegionCell.at(GroundPoint(x + 1, z + 1)), heights, buildings = houses.result(), place = place)

  private def build(quarter: LandQuarter, lots: LandLots, use: LandUse): Unit = {
    // no quarter goes farther from its middle
    val reach = 620.0
    val (blocks, rows) = (Math.ceil(reach / lots.block).toInt, Math.ceil(reach / lots.rows).toInt)
    for (row <- -rows until rows; block <- -blocks until blocks) {
      val seed = LandParcels.hash(LandParcels.hash(quarter.seed + row * 2, block * 64), use.ordinal)
      val (first, start) = (block * lots.block + lots.street / 2, row * lots.rows)
      for (half <- 0 to 1; lot <- 0 until lots.inBlock) {
        val own = LandParcels.hash(seed + half, lot)
        // where a house ends the next one begins: no two are of one width
        def border(number: Int): Double =
          first + number * lots.width + (if (number == 0 || number == lots.inBlock) 0 else (LandParcels.share(LandParcels.hash(seed + half, number), 7) - 0.5) * 0.36 * lots.width)
        val (from, to) = (border(lot), border(lot + 1))
        val size = LotHouse.of(quarter, lots, use, own, width = to - from, grown = 1 / Math.sqrt(kept))
        val free = (to - from - size.length) / 2
        val fromStreet = lots.street / 2 + size.setback + size.depth / 2
        val share = kept * (if (use == LandUse.Town) quarter.built else 0.7)
        if (LandParcels.share(own, 1) < share)
          add(quarter, use, size, along = (from + to) / 2 + free * (LandParcels.share(own, 8) - 0.5), aside = start + (if (half == 0) fromStreet else lots.rows - fromStreet), isAcross = false, own)
      }
      // the short sides of a block close its yard
      if (use == LandUse.Town && quarter.isClosed && kept == 1) for (end <- 0 to 1) {
        val own = LandParcels.hash(seed + 5, end)
        val size = LotHouse.of(quarter, lots, use, own, width = lots.rows - lots.street - 2 * LotHouse.closedDepth, grown = 1)
        val along = if (end == 0) first + size.depth / 2 else first + lots.block - lots.street - size.depth / 2
        if (LandParcels.share(own, 1) < 0.8) add(quarter, use, size, along, aside = start + lots.rows / 2, isAcross = true, own)
      }
    }
  }

  /** if it stands wholly on its own ground
   *
   * @param isAcross its length lies across the rows */
  private def add(quarter: LandQuarter, use: LandUse, size: LotHouse, along: Double, aside: Double, isAcross: Boolean, seed: Int): Unit = {
    def isOwn(atX: Double, atZ: Double): Boolean = map.at(atX, atZ) == use && (quarters.at(atX, atZ) eq quarter)

    val (atX, atZ) = (quarter.xOf(along, aside), quarter.zOf(along, aside))
    if (atX >= x && atX < x + side && atZ >= z && atZ < z + side && isOwn(atX, atZ)) {
      val (halfAlong, halfAside) = if (isAcross) (size.depth / 2, size.length / 2) else (size.length / 2, size.depth / 2)
      val corners = FlatArray.tabulate[GroundPoint](4) { i =>
        val (a, b) = (along + LandHouses.alongs(i) * halfAlong, aside + LandHouses.asides(i) * halfAside)
        GroundPoint(quarter.xOf(a, b), quarter.zOf(a, b))
      }
      if ((0 until 4).forall(i => isOwn(corners(i).x, corners(i).z))) {
        val id = seed * 4L + 1
        val (fallAlong, fallAside) = if (isAcross) (1.0, 0.0) else (0.0, 1.0)
        val fall = GroundPoint(quarter.xOf(fallAlong, fallAside) - quarter.x, quarter.zOf(fallAlong, fallAside) - quarter.z)
        houses += Building(id, id, new GroundShape(corners), foot = GroundPoint(atX, atZ), size.kind, size.height, size.levels, roof = size.roof, roofHeight = size.roofHeight, roofFall = fall,
          roofMaterial = size.roofMaterial, isRoofGuessed = true, isFallGuessed = true, isRoofMaterialGuessed = true)
      }
    }
  }
}


private object LandHouses {
  /** counterclockwise as seen from above */
  private val alongs = Array(-1, -1, 1, 1)
  private val asides = Array(-1, 1, 1, -1)
}


/** What stands on a lot.
 *
 * @param length  along the street, metres
 * @param setback from the lot's border by the street
 * @param height  with the roof */
final case class LotHouse(kind: BuildingKind, length: Double, depth: Double, setback: Double, height: Double, roof: RoofShape, roofHeight: Double, roofMaterial: RoofMaterial | Null) derives CanEqual {
  def levels: Int = Math.max(1, Math.round((height - roofHeight) / kind.levelHeight).toInt)
}


object LotHouse {
  /** of a house in a closed row */
  val closedDepth = 12.5

  /** @param width of the lot, metres
   * @param grown times the size of a true one */
  def of(quarter: LandQuarter, lots: LandLots, use: LandUse, seed: Int, width: Double, grown: Double): LotHouse = {
    def share(number: Int): Double = LandParcels.share(seed, number + 30)
    val (town, room) = (quarter.town, lots.depth - 3)

    /** @param walls metres to the eaves */
    def house(kind: BuildingKind, length: Double, depth: Double, setback: Double, walls: Double, usual: UsualRoof, isFlat: Boolean): LotHouse =
      if (isFlat || usual.shape == RoofShape.Flat) LotHouse(kind, length, depth, setback, walls, RoofShape.Flat, roofHeight = 0, if (usual.shape == RoofShape.Flat) usual.material else RoofMaterial.Felt)
      else {
        val slope = if (usual.slope > 0) usual.slope else steep
        val rise = Math.min(Math.min(depth, 12) / 2 * Math.tan(slope) * (0.85 + 0.3 * share(4)), 6)
        val shape = if (usual.shape == RoofShape.Mansard || share(7) > 0.25) usual.shape else if (usual.shape == RoofShape.Hipped) RoofShape.Gabled else RoofShape.Hipped
        LotHouse(kind, length, depth, setback, walls + rise, shape, rise, usual.material)
      }

    if (use == LandUse.Works) {
      val length = Math.min(width - 6, (30 + 50 * share(1)) * grown)
      LotHouse(BuildingKind.Industrial, length, Math.min(room, (20 + 32 * share(2)) * grown), setback = 2, height = 5.5 + 8 * share(3) * share(4), RoofShape.Flat, roofHeight = 0, roofMaterial = null)
    } else if (quarter.isTall && share(1) < 0.62) {
      // blocks of flats, here and there one much higher
      val height = town.height * (0.8 + 0.5 * share(2)) * (if (share(3) < 0.08) 1.7 else 1.0)
      val isTower = share(8) < 0.2
      val length = if (isTower) 20 * grown else Math.min(width - 4, (30 + 45 * share(5)) * grown)
      house(BuildingKind.Apartments, length, Math.min(room, (if (isTower) 19 else 13.5) * grown), setback = 4, height, town.roofs.flats, isFlat = height > 19)
    } else if (quarter.isClosed)
      house(BuildingKind.Apartments, width, closedDepth, setback = 0, town.height * (0.75 + 0.5 * share(2)), town.roofs.inRows, isFlat = share(6) > town.sloping)
    else {
      val depth = Math.min(room, (8.2 + 2.8 * share(1)) * grown)
      val length = Math.clamp(width * (0.52 + 0.25 * share(2)), 8.8, 16 * grown)
      house(BuildingKind.House, length, depth, setback = Math.min(6 * share(5), Math.max(room - depth, 0)), if (share(3) < 0.5) 3.4 else 5.9, town.roofs.alone, isFlat = share(6) > Math.max(town.sloping, 0.5) + 0.35)
    }
  }

  /** radians, of a mansard: its lower slope stands almost upright */
  private val steep = Math.toRadians(35)
}
