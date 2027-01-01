package me.kright.prostor.scenery.around

import me.kright.gametools.mathutil.MathUtil.{clamp, smoothStep}
import me.kright.prostor.model.LinearColor
import me.kright.prostor.nature.Noise
import me.kright.prostor.region.{GroundCover, GroundPoint}
import me.kright.prostor.region.surface.DrySummer
import me.kright.prostor.scenery.WideSquare
import me.kright.prostor.scenery.streets.GroundPattern

/** Colours of a [[WideSquare]], as they are seen from a hundred metres on. For one thread: the last colour is in its fields.
 *
 * @param texel   metres: what is finer is not drawn, or it would be sand in the eyes
 * @param dryness of [[DrySummer]] */
final class LandPainter(texel: Double, wide: WideSquare, dryness: Double) {
  import LandPainter.{meadow as _, rock as _, *}
  import wide.{map, quarters}

  var r, g, b = 0.0
  private val parcels = new LandParcels
  private val roofed = new PointShares(map.columns, map.rows)((column, row) => map(column, row) == LandUse.Roof || map(column, row) == LandUse.WideRoof)
  private val roofs = RoofColors.at(wide.square, wide.region)
  private val fields = GroundPattern.crops.map(DrySummer.tinted(_, GroundCover.Field, dryness))
  private val meadow = DrySummer.tinted(LandPainter.meadow, GroundCover.Meadow, dryness)
  private val garden = DrySummer.tinted(GroundCover.garden, GroundCover.Yard, dryness)
  private val rock = DrySummer.tinted(LandPainter.rock, GroundCover.Rock, dryness)

  /** at a point of the map */
  def paint(column: Int, row: Int): Unit = {
    val (x, z) = (map.x + column * map.step, map.z + row * map.step)
    map(column, row) match {
      case LandUse.Fields => paintField(x, z)
      case LandUse.Meadow => take(meadow, 1 + 0.15 * Noise.octaves(x / 60, z / 60, 3))
      case LandUse.Lawn => takeTinted(GroundCover.Lawn.color, GroundCover.Lawn, 1 + 0.15 * Noise.octaves(x / 60, z / 60, 3))
      case LandUse.Wood => paintWood(x, z)
      case LandUse.Town => paintTown(x, z)
      case LandUse.Works =>
        take(yard, 0.9 + 0.35 * Noise.octaves(x / 35, z / 35, 3))
        if (Noise.octaves(x / 70 + 9, z / 70, 2) > 0.15) blend(garden, 0.8)
        paintStreet(quarters.at(x, z).works, x, z)
      case LandUse.Water => take(water, 1)
      case LandUse.Road => take(road, 1)
      case LandUse.Sand => take(sand, 1 + 0.15 * Noise.octaves(x / 40, z / 40, 3))
      case LandUse.Rock => take(rock, 1 + 0.5 * Noise.octaves(x / 50, z / 50, 4))
      case LandUse.Roof => take(roofs.of(x, z), 1)
      case LandUse.WideRoof => take(roofs.ofWide(x, z), 1)
      case LandUse.Cliff => takeTinted(GroundPattern.ofRock(x, wide.height(x, z), z, wide.normal(x, z, Math.max(texel, 10))), GroundCover.Rock, 1)
      case told => paintTold(told.cover.nn, column, row, x, z)
    }
    // wide spots: nothing is of one colour over a kilometre
    dim(1 + 0.10 * Noise.octaves(x / 900, z / 900, 2))
  }

  /** as [[me.kright.prostor.region.BuiltShare]] has it of a cell */
  private def builtAt(column: Int, row: Int): Double = roofed.share(column, row, reach = Math.max(1, Math.round(24 / map.step).toInt))

  /** as the cells have it from afar */
  private def paintTold(cover: GroundCover, column: Int, row: Int, x: Double, z: Double): Unit = {
    val pattern = GroundPattern.color(cover, x, z)
    if (pattern != null) takeTinted(pattern, cover, 1)
    else if (cover != GroundCover.Yard) takeTinted(cover.color, cover, 1)
    else {
      val share = builtAt(column, row)
      take(cover.meanColor(share, GroundPoint(x, z), dryness), 1)
      // the trees between the houses
      blend(wood, 0.25 * (1 - smoothStep(0.15, 0.45, share)))
    }
  }

  /** Light of the lamps along the streets of a town, 0 to 1. From afar they are one line. */
  def lamps(column: Int, row: Int): Double = map(column, row) match {
    case use@(LandUse.Town | LandUse.Works) =>
      val (x, z) = (map.x + column * map.step, map.z + row * map.step)
      val quarter = quarters.at(x, z)
      val lots = if (use == LandUse.Town) quarter.homes else quarter.works
      val (along, aside) = (quarter.along(x, z), quarter.aside(x, z))
      val alongRow = Math.abs(aside / lots.rows - Math.rint(aside / lots.rows)) * lots.rows
      val acrossRow = Math.abs(along / lots.block - Math.rint(along / lots.block)) * lots.block
      Math.max(pool(along, alongRow, texel), pool(aside, acrossRow, texel))
    case use@(LandUse.Asphalt | LandUse.Slabs) => use.lampLight(builtAt(column, row))
    case _ => 0
  }

  private def paintField(x: Double, z: Double): Unit = {
    parcels.at(x, z)
    val color = fields((LandParcels.share(parcels.seed, 11) * fields.length).toInt)
    take(color, 0.86 + 0.28 * LandParcels.share(parcels.seed, 12))
    dim(1 + 0.10 * Noise.octaves(x / 45, z / 45, 3))
    if (texel < 5) {
      // the tracks of a tractor, each 18 m
      val way = Math.abs(parcels.across / 18 - Math.rint(parcels.across / 18)) * 18
      dim(1 - 0.10 * (1 - smoothStep(0.6, 1 + texel, way)))
    }
    // a border of grass, here and there with bushes
    val bushes = if (LandParcels.share(parcels.seed, 13) < 0.3) 1.0 else 0.35
    val width = 2 + 1.2 * texel
    val border = (1 - smoothStep(0.3 * width, width, parcels.toBorder)) * bushes
    if (border > 0) blend(hedge, border * clamp(6 / texel)(0.25, 1))
  }

  /** crowns, light where the sun comes to them */
  private def paintWood(x: Double, z: Double): Unit = {
    val stand = Noise.octaves(x / 240, z / 240, 3)
    take(wood, 1)
    if (stand > 0) blend(darkWood, Math.min(1, 2.2 * stand))
    if (texel < 6) dim(0.72 + 0.62 * crown(x, z, 8.5))
    dim(1 + 0.16 * Noise.value(x / 27, z / 27))
  }

  /** 1 in the middle of a crown to 0 between them */
  private def crown(x: Double, z: Double, side: Double): Double = {
    val (column, row) = (Math.floor(x / side).toInt, Math.floor(z / side).toInt)
    var most = 0.0
    var i = 0
    while (i < 9) {
      val (atColumn, atRow) = (column + i % 3 - 1, row + i / 3 - 1)
      val seed = LandParcels.hash(atColumn, atRow)
      val dx = (atColumn + 0.15 + 0.7 * LandParcels.share(seed, 1)) * side - x
      val dz = (atRow + 0.15 + 0.7 * LandParcels.share(seed, 2)) * side - z
      val radius = side * (0.55 + 0.3 * LandParcels.share(seed, 3))
      most = Math.max(most, (1 - (dx * dx + dz * dz) / (radius * radius)) * (0.75 + 0.25 * LandParcels.share(seed, 4)))
      i += 1
    }
    most
  }

  /** gardens with their trees; the houses stand on it */
  private def paintTown(x: Double, z: Double): Unit = {
    val quarter = quarters.at(x, z)
    if (quarter.isClosed) {
      take(garden, 0.95 + 0.25 * Noise.octaves(x / 19, z / 19, 2))
      blend(GroundCover.court, 0.45 * smoothStep(-0.1, 0.25, Noise.octaves(x / 26 + 5, z / 26, 2)))
    } else {
      take(garden, 1 + 0.35 * Noise.octaves(x / 19, z / 19, 2))
      blend(wood, 0.30)
      if (texel < 6) {
        val tree = crown(x, z, 11)
        if (tree > 0.25 && Noise.value(x / 23, z / 23) > -0.25) blend(wood, 0.9)
      }
    }
    if (wide.square.side > WideSquare.farthestHouses && LandParcels.share(LandParcels.hash(Math.floor(x / 13).toInt, Math.floor(z / 13).toInt), 5) < Math.min(0.4, 0.015 * quarter.town.perHectare)) take(roofs.of(x, z), 1)
    paintStreet(quarter.homes, x, z)
  }

  private def paintStreet(lots: LandLots, x: Double, z: Double): Unit = {
    val quarter = quarters.at(x, z)
    val half = lots.street * 0.40
    val street = 1 - smoothStep(half, half + 0.7 + texel, lots.toStreet(quarter.along(x, z), quarter.aside(x, z)))
    if (street > 0) blend(road, street * clamp(9 / texel)(0.25, 1))
  }

  private def take(color: LinearColor, light: Double): Unit = {
    r = color.r * light
    g = color.g * light
    b = color.b * light
  }

  private def takeTinted(color: LinearColor, cover: GroundCover, light: Double): Unit = take(DrySummer.tinted(color, cover, dryness), light)

  private def dim(light: Double): Unit = {
    r *= light
    g *= light
    b *= light
  }

  private def blend(color: LinearColor, share: Double): Unit = {
    r += (color.r - r) * share
    g += (color.g - g) * share
    b += (color.b - b) * share
  }
}


private object LandPainter {
  /** metres from a lamp to the next */
  private inline val lampStep = 34.0

  /** @param off metres from the middle of the street */
  private def pool(along: Double, off: Double, texel: Double): Double = {
    val far = Math.hypot(Math.abs(along / lampStep - Math.rint(along / lampStep)) * lampStep, off)
    val near = Math.exp(-far * far / 45)
    // as much light in all, however wide it is drawn
    val wide = 40 + texel * texel
    val line = 0.35 * Math.sqrt(40 / wide) * Math.exp(-off * off / wide)
    near + (line - near) * smoothStep(3, 12, texel)
  }

  // of grass: as the ground of the city has it, or its border would be seen
  private val meadow = LinearColor(0.064, 0.096, 0.030)
  private val hedge = LinearColor(0.034, 0.054, 0.020)
  private val wood = LinearColor(0.038, 0.062, 0.021)
  private val darkWood = LinearColor(0.024, 0.043, 0.019)
  private val sand = LinearColor(0.30, 0.25, 0.165)
  private val rock = LinearColor(0.16, 0.152, 0.138)
  private val yard = LinearColor(0.15, 0.148, 0.135)
  private val water = LinearColor(0.040, 0.052, 0.055)
  private val road = LinearColor(0.078, 0.078, 0.079)
}
