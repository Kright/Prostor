package me.kright.prostor.nature

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.nature.ground.PlotSides

import scala.collection.immutable.ArraySeq

/** A piece of a [[Land]] whose ground a program draws by itself: a town, an airfield, a quarry, a race track of a file, a house with a cellar. Inside of it [[Ground]] draws nothing and nothing grows.
 *
 * @param outline corners, either way round, whatever their `y`
 * @param holes   where the land is as ever, as in the middle of a track
 * @param height  metres of its ground for who asks the land, as `wild` of a [[Land]]; null for one that is as high as the land would be there
 * @param step    metres at most between the corners that the program's ground has along the [[border]]. By default so many that one which follows the land closely fits as well */
final class Plot(val outline: Array[Pga3dPoint], val holes: ArraySeq[Array[Pga3dPoint]] = ArraySeq.empty, val height: ((Double, Double) => Double) | Null = null, val step: Double = 1) {
  import Plot.*

  /** each closed, and turned so that from a side that goes by (dx, dz) the land is towards (dz, -dx) */
  private[nature] val rings: ArraySeq[Array[Pga3dPoint]] = turned(outline, isHole = false) +: holes.map(turned(_, isHole = true))
  /** Where the land meets the ground of the program, the outline and then each hole: in each of these corners as high as [[Land.heightAround]], and straight between them. A side is divided evenly. Their `y` is 0. */
  lazy val border: ArraySeq[Array[Pga3dPoint]] = rings.map(divided(_, step))
  private val sides = new PlotSides(rings)

  /** Metres on the map to its border, below zero inside. Farther than `within` it is infinity, and minus infinity deep inside. */
  def fromBorder(x: Double, z: Double, within: Double = Double.PositiveInfinity): Double = sides.metresTo(x, z, within)
}


object Plot {
  /** from the corner of the least x and z to the opposite one */
  def rectangle(x: Double, z: Double, toX: Double, toZ: Double, height: ((Double, Double) => Double) | Null = null, step: Double = 1): Plot =
    new Plot(Array(Pga3dPoint(x, 0, z), Pga3dPoint(toX, 0, z), Pga3dPoint(toX, 0, toZ), Pga3dPoint(x, 0, toZ)), height = height, step = step)

  /** its sides cut into even pieces no longer than that, straight in height as well */
  private[nature] def divided(ring: Array[Pga3dPoint], most: Double): Array[Pga3dPoint] = ring.indices.toArray.flatMap { i =>
    val (from, way) = (ring(i), ring((i + 1) % ring.length) - ring(i))
    val count = Math.ceil(Math.hypot(way.x, way.z) / most - 1e-6).toInt
    Array.tabulate(count)(k => from + way * (k.toDouble / count))
  }

  private def turned(corners: Array[Pga3dPoint], isHole: Boolean): Array[Pga3dPoint] = {
    val ring = corners.indices.filter(i => corners(i).x != corners((i + 1) % corners.length).x || corners(i).z != corners((i + 1) % corners.length).z).map(i => Pga3dPoint(corners(i).x, 0, corners(i).z)).toArray
    var area = 0.0
    for (i <- FastRange(ring.length)) {
      val next = ring((i + 1) % ring.length)
      area += ring(i).x * next.z - next.x * ring(i).z
    }
    require(ring.length > 2 && area != 0, s"an outline of a plot with ${corners.length} corners encloses nothing")
    if (area > 0 != isHole) ring else ring.reverse
  }
}
