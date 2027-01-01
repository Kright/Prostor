package me.kright.prostor.scenery.around

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.{CellRange, HeightMap, WorldCell}
import me.kright.prostor.region.*
import org.locationtech.jts.geom.Envelope
import org.locationtech.jts.geom.util.AffineTransformation
import org.locationtech.jts.operation.overlayng.OverlayNG

import scala.collection.immutable.ArraySeq

/** The land around a region as the map has it, to 10 km from it; beyond that by numbers, and the sea goes on. */
final class KnownLand(region: Region, land: RegionOverview) extends LandAround {
  private val cells = region.cells
  private val beyond = new BorderHeights(land.west, land.north, land.east, land.south, blend = 2500, (x, z) => land.heights.bed(x, z), (x, z) => Math.max(land.heights.bed(x, z), land.heights.water(x, z)))
  private val areas = land.areas.flatMap(area => KnownLand.useOf(area.kind).map(use => (towardsRegion(area.shape), Jts.box(area.shape.outline), use))).flatMap((shapes, box, use) => shapes.map((_, box, use)))
  /** No coast is known here, and the region is in water all the same: then there is none for as far as one sees. */
  private val isAtSea: Boolean = !land.waters.exists(_.kind == WaterKind.Sea) && {
    val middle = region.cell(cells.cells.apply(cells.columns * cells.rows / 2))
    middle.waters.filter(_.kind == WaterKind.Sea).map(_.shape.area).sum > 0.99 * RegionCell.side * RegionCell.side
  }
  /** where the sea is, on a coarse net */
  private val sea: LandMap = {
    val map = coarse()
    if (isAtSea) map.fillAll((_, _) => LandUse.Water)
    for (water <- land.waters if water.kind == WaterKind.Sea) map.fill(water.shape, LandUse.Water)
    map
  }
  private val beyondSea = new SeaBeyond(land.west, land.north, land.east, land.south, sea.step)((x, z) => sea.at(x, z) == LandUse.Water)
  private val lakes = (land.waters.flatMap(water => towardsRegion(water.shape)) ++ beyondSea.shapes ++ Option.when(isAtSea)(GroundShape.rectangle(land.west, land.north, land.east, land.south))).map(shape => (shape, Jts.box(shape.outline)))
  /** the share of the ground that is built up, within some 400 m of the points of a coarse net */
  private val built: HeightMap = {
    val map = coarse()
    for ((shape, _, use) <- areas) map.fill(shape, use)
    fillBorder(map)
    val shares = ArrayView2dFlat[Double](map.rows, map.columns)
    val towns = new PointShares(map.columns, map.rows)((column, row) => map(column, row) == LandUse.Town || map(column, row) == LandUse.Works)
    val open = new PointShares(map.columns, map.rows)((column, row) => map(column, row) != LandUse.Wood)
    for (row <- FastRange(map.rows); column <- FastRange(map.columns)) shares(row, column) = towns.count(column, row, KnownLand.around) / Math.max(open.count(column, row, KnownLand.around), 1).toDouble
    new HeightMap(map.x, map.z, map.step, shares)
  }
  /** what the region has beside its border: its towns go on over it */
  private def fillBorder(map: LandMap): Unit = {
    val reach = (KnownLand.around + 1) * map.step
    val blocks = CellRange.around(cells.west, cells.north, cells.east - 1, cells.south - 1, GroundMap.side)
    for (block <- blocks.cells if block.west < cells.west + reach || block.east > cells.east - reach || block.north < cells.north + reach || block.south > cells.south - reach) {
      val known = region.groundMap(block, along = 128)
      for (row <- FastRange(map.rowFrom(block.north), map.rowFrom(block.south)); column <- FastRange(map.columnFrom(block.west), map.columnFrom(block.east))) {
        val (x, z) = (map.x + column * map.step, map.z + row * map.step)
        val hasRoof = (0 until 9).exists { i =>
          val thing = known.at(x + (i % 3 - 1) * known.step, z + (i / 3 - 1) * known.step)
          thing == GroundMap.roof || thing == GroundMap.wideRoof
        }
        if (known.at(x, z) != GroundMap.unknown) map(column, row) = if (hasRoof) LandUse.Town else LandUse.Meadow
      }
    }
  }

  private val sloping = slopingOf(region)
  private val roofs = RoofCustom.at(region.middle)

  override def height(x: Double, z: Double): Double = {
    val height = if (isAtSea) 0 else beyond.height(x, z)
    if (isAtSea || beyondSea.contains(x, z)) Math.min(height, water(x, z) - 3) else height
  }

  // what is known of the ground there is the bed of the ocean
  override def water(x: Double, z: Double): Double = if (isAtSea) 0 else land.heights.water(x, z)

  override def waters(x: Double, z: Double, side: Double): ArraySeq[GroundShape] = {
    val square = SeaBeyond.boxOf(x, z, side)
    lakes.filter(_(1).intersects(square)).map(_(0))
  }

  override def fill(map: LandMap): Unit = {
    map.fillAll { (x, z) =>
      if (x < land.west || x > land.east || z < land.north || z > land.south) {
        if (beyondSea.contains(x, z)) LandUse.Water else InventedLand.use(x, z)
      } else if (land.homes.isBareTown && land.homes.perHectare(x, z) > 1.5) LandUse.Town
      else {
        // the map leaves gaps within towns: no corn grows there
        val built = builtAround(x, z)
        if (built > 0.45) LandUse.Town else if (built > 0.2) LandUse.Meadow else InventedLand.open(x, z)
      }
    }
    val square = SeaBeyond.boxOf(map.x, map.z, map.step * Math.max(map.columns, map.rows))
    for ((shape, box, use) <- areas if box.intersects(square)) map.fill(shape, use)
    for (river <- land.rivers if Jts.box(river.line.points).intersects(square)) map.draw(river.line, river.width, LandUse.Water)
    for ((shape, box) <- lakes if box.intersects(square)) map.fill(shape, LandUse.Water)
    // from afar only the wide ones are more than a hair
    for (road <- land.roads if road.width > 0.35 * map.step && Jts.box(road.line.points).intersects(square)) map.draw(road.line, road.width, LandUse.Road)
  }

  override def town(x: Double, z: Double): TownKind = TownKind(land.homes.perHectare(x, z), land.homes.height(x, z), sloping, roofs, region.middle)

  override def isOpenSea(square: WorldCell): Boolean =
    (0 until 25).forall(i => sea.at(square.west + i % 5 * square.side / 4, square.north + i / 5 * square.side / 4) == LandUse.Water) &&
      LandSheets.waterIn(this, square.west, square.north, square.side).getArea > (1 - 1e-6) * square.side * square.side

  private def coarse(): LandMap = {
    val step = 100.0
    val map = new LandMap(land.west, land.north, step, Math.ceil((land.east - land.west) / step).toInt + 1, Math.ceil((land.south - land.north) / step).toInt + 1)
    map.fillAll((_, _) => LandUse.Fields)
    map
  }

  private def builtAround(x: Double, z: Double): Double = built.height(x, z)

  override def roadAngle(x: Double, z: Double): Double = {
    var least = KnownLand.nearRoad * KnownLand.nearRoad
    var angle = Double.NaN
    for (road <- land.roads; i <- FastRange(road.line.points.size - 1)) {
      val (from, to) = (road.line.points(i), road.line.points(i + 1))
      val (wayX, wayZ) = (to.x - from.x, to.z - from.z)
      val share = Math.clamp(((x - from.x) * wayX + (z - from.z) * wayZ) / Math.max(wayX * wayX + wayZ * wayZ, 1e-9), 0.0, 1.0)
      val (dx, dz) = (from.x + wayX * share - x, from.z + wayZ * share - z)
      val far = dx * dx + dz * dz
      if (far < least && wayX * wayX + wayZ * wayZ > 900) {
        least = far
        angle = Math.atan2(wayZ, wayX)
      }
    }
    angle
  }

  /** The shapes end somewhat before the cells: what is near the region is there once more, a step nearer to it. */
  private def towardsRegion(shape: GroundShape): ArraySeq[GroundShape] = {
    val box = Jts.box(shape.outline)
    val near = KnownLand.gap + 5
    val moves = ArraySeq(
      (box.getMaxX > cells.west - near && box.getMinX < cells.west, 1, 0), (box.getMinX < cells.east + near && box.getMaxX > cells.east, -1, 0),
      (box.getMaxY > cells.north - near && box.getMinY < cells.north, 0, 1), (box.getMinY < cells.south + near && box.getMaxY > cells.south, 0, -1)).filter(_(0))
    if (moves.isEmpty || !box.intersects(new Envelope(cells.west - near, cells.east + near, cells.north - near, cells.south + near))) ArraySeq(shape)
    else {
      val moved = moves.foldLeft(shape.toJts: org.locationtech.jts.geom.Geometry) { case (all, (_, alongX, alongZ)) =>
        val copy = AffineTransformation.translationInstance(alongX * KnownLand.gap, alongZ * KnownLand.gap).nn.transform(shape.toJts).nn
        Jts.overlay(all, copy, OverlayNG.UNION)
      }
      GroundShape.of(moved)
    }
  }

  /** the share of roofs that slope at the border of the region */
  private def slopingOf(region: Region): Double = {
    val border = region.cells.cells.filter(cell => cell.ix == cells.firstX || cell.ix == cells.lastX || cell.iz == cells.firstZ || cell.iz == cells.lastZ)
    val plans = border.indices.by(Math.max(1, border.length / 12)).map(i => region.cell(border(i)))
    val houses = plans.flatMap(_.buildings).filter(_.shape.area > 60)
    if (houses.length < 20) 0.8 else houses.count(_.roof != RoofShape.Flat).toDouble / houses.length
  }
}


private object KnownLand {
  /** metres between the shapes and the cells, at most */
  private val gap = 26.0
  /** points of a coarse net, 100 m apart */
  private inline val around = 4
  /** metres from which a road still turns a quarter */
  private inline val nearRoad = 900.0

  /** none for what is too small to be seen from afar */
  private def useOf(kind: AreaKind): Option[LandUse] = kind match {
    case AreaKind.Residential | AreaKind.Commercial => Some(LandUse.Town)
    case AreaKind.Industrial | AreaKind.Railway | AreaKind.Construction => Some(LandUse.Works)
    case AreaKind.Farmland => Some(LandUse.Fields)
    case AreaKind.Wood => Some(LandUse.Wood)
    case AreaKind.Meadow | AreaKind.Scrub | AreaKind.Wetland => Some(LandUse.Meadow)
    case AreaKind.Park | AreaKind.Cemetery | AreaKind.Grass | AreaKind.Garden => Some(LandUse.Lawn)
    case AreaKind.Sand => Some(LandUse.Sand)
    case AreaKind.Rock => Some(LandUse.Rock)
    case _ => None
  }
}
