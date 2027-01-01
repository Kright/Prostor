package me.kright.prostor.scenery.streets

import me.kright.gametools.mathutil.MathUtil.{interpolate, smoothStep}
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.model.LinearColor
import me.kright.prostor.region.GroundCover

/** Wide spots, plots and crops of open ground, for the picture of a cell from afar: the same formulas as in `ground_surface.glsl`, at the same places of the world, or a cell would change its fields as one comes nearer.
 * They are made of hashes of whole metres and repeat nowhere. */
object GroundPattern {
  /** in June: green and ripe corn, beet, grass, a field that lies open */
  val crops: Array[LinearColor] = Array(LinearColor(0.105, 0.135, 0.040), LinearColor(0.215, 0.180, 0.075), LinearColor(0.070, 0.115, 0.032), LinearColor(0.150, 0.150, 0.055), LinearColor(0.265, 0.215, 0.095),
    LinearColor(0.060, 0.098, 0.030), LinearColor(0.085, 0.125, 0.038), LinearColor(0.145, 0.108, 0.070), LinearColor(0.120, 0.150, 0.048))
  val weeds: LinearColor = LinearColor(0.070, 0.090, 0.034)
  val darkEarth: LinearColor = LinearColor(0.100, 0.078, 0.055)
  val lightEarth: LinearColor = LinearColor(0.205, 0.172, 0.125)
  /** of works: asphalt old and new, plates of concrete, gravel */
  val yards: Array[LinearColor] = Array(LinearColor(0.090, 0.089, 0.087), LinearColor(0.062, 0.062, 0.064), LinearColor(0.160, 0.155, 0.142), LinearColor(0.150, 0.130, 0.100))

  /** of rock: old, broken lately, wet by what runs down */
  val rocks: Array[LinearColor] = Array(LinearColor(0.135, 0.122, 0.104), LinearColor(0.225, 0.200, 0.165), LinearColor(0.050, 0.046, 0.042))

  /** null for what has no pattern of its own, and for rock, which has [[ofRock]] */
  def color(cover: GroundCover, x: Double, z: Double): LinearColor | Null = cover match {
    case GroundCover.Field =>
      val hash = plot(x, z, block = 1100, width = 310, depth = 130)
      crops((hash * crops.length).toInt) * ((0.86 + 0.28 * (hash * 91.7 % 1)) * tone(x, z))
    case GroundCover.Works =>
      val yard = yards(yardOf(plot(x, z, block = 700, width = 52, depth = 38)))
      val dusty = LinearColor.interpolate(yard, lightEarth, 0.5 * smoothStep(0.55, 0.80, spots(x, z, 61, 23)))
      LinearColor.interpolate(dusty, weeds, 0.7 * smoothStep(0.62, 0.80, spots(x, z, 43, 19))) * tone(x, z)
    case GroundCover.Waste =>
      val earth = LinearColor.interpolate(darkEarth, lightEarth, smoothStep(0.2, 0.8, spots(x, z, 71, 29)))
      LinearColor.interpolate(earth, weeds, 0.85 * smoothStep(0.48, 0.66, spots(x, z, 47, 17))) * tone(x, z)
    case GroundCover.Cinders =>
      val earth = LinearColor.interpolate(GroundCover.Cinders.color, lightEarth, 0.45 * smoothStep(0.45, 0.75, spots(x, z, 71, 29)))
      LinearColor.interpolate(earth, weeds, 0.75 * smoothStep(0.52, 0.70, spots(x, z, 47, 17))) * tone(x, z)
    case _ => null
  }

  /** @param y      metres over the sea
   * @param normal of the slope */
  def ofRock(x: Double, y: Double, z: Double, normal: Pga3dVector): LinearColor = {
    val toSouth = smoothStep(0.3, 0.7, normal.z * normal.z / Math.max(normal.x * normal.x + normal.z * normal.z, 1e-6))
    def slope(wide: Int, high: Int): Double = interpolate(stripe(z, y, wide, high), stripe(x, y, wide, high), toSouth)
    val steep = smoothStep(0.10, 0.35, 1 - normal.y)
    val dry = LinearColor.interpolate(rocks(0), rocks(1), smoothStep(0.25, 0.75, spots(x, z, 71, 29)))
    val wet = LinearColor.interpolate(dry, rocks(2), 0.8 * steep * smoothStep(0.48, 0.72, 0.6 * slope(11, 160) + 0.4 * slope(4, 70)))
    // as for a pixel of 2 m
    val crack = 1 - 0.6 * (0.03 / 0.17) * (1 - smoothStep(0, 0.17, Math.abs(slope(67, 19) - 0.5)))
    LinearColor.interpolate(wet * crack, weeds, 0.8 * (1 - steep) * smoothStep(0.45, 0.62, spots(x, z, 47, 17)))
  }

  /** which of [[yards]] a plot of works has */
  private def yardOf(hash: Double): Int = if (hash < 0.48) 0 else if (hash < 0.66) 1 else if (hash < 0.86) 2 else 3

  private def tone(x: Double, z: Double): Double = 0.88 + 0.24 * spots(x, z, 211, 83)

  /** 0 to 1, of two sizes */
  private def spots(x: Double, z: Double, wide: Int, small: Int): Double = 0.62 * spot(x, z, wide) + 0.38 * spot(x, z, small)

  private def spot(x: Double, z: Double, size: Int): Double = stripe(x, z, size, size)

  private def stripe(x: Double, y: Double, wide: Int, high: Int): Double = {
    val (column, row) = (Math.floor(x / wide).toInt, Math.floor(y / high).toInt)
    val (u, v) = (smoothStep(0, 1, x / wide - column), smoothStep(0, 1, y / high - row))
    interpolate(interpolate(hash(column + wide, row), hash(column + wide + 1, row), u), interpolate(hash(column + wide, row + 1), hash(column + wide + 1, row + 1), u), v)
  }

  /** The number of the plot, 0 to 1. Each block of the world has its own direction, its rows are shifted by each other. */
  private def plot(x: Double, z: Double, block: Int, width: Double, depth: Double): Double = {
    val (column, row) = (Math.floor(x / block).toInt, Math.floor(z / block).toInt)
    val (toEast, toSouth) = (x - (column + 0.5) * block, z - (row + 0.5) * block)
    val turn = hash(column + block, row) * Math.PI
    val (cos, sin) = (Math.cos(turn), Math.sin(turn))
    val line = Math.floor((sin * toEast + cos * toSouth) / depth)
    val along = (cos * toEast - sin * toSouth) / width + hash(line.toInt + block, column * 31 + row)
    hash(Math.floor(along).toInt + column * 57, line.toInt + row * 91)
  }

  /** hashOf of the shader */
  private def hash(x: Int, y: Int): Double = {
    var h = x * 374761393 + y * 668265263
    h = (h ^ (h >>> 13)) * 1274126177
    ((h ^ (h >>> 16)) & 0xffff) / 65536.0
  }
}
