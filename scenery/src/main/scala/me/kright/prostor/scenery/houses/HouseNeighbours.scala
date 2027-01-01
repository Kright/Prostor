package me.kright.prostor.scenery.houses

import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.{ArrayBuffer, HashMap}

/** What stands beside what in a cell: which walls lean on another house, and which look at a street.
 *
 * @param feet metres over the sea of the foot of each house */
final class HouseNeighbours(plan: RegionCell, houses: ArraySeq[Building], feet: Array[Double]) {
  private val side = 32.0
  private val squares = HashMap[Long, ArrayBuffer[Int]]()
  for (i <- houses.indices) {
    val outline = houses(i).shape.outline
    val xs = (0 until outline.size).map(outline(_).x)
    val zs = (0 until outline.size).map(outline(_).z)
    for (ix <- Math.floor(xs.min / side).toInt to Math.floor(xs.max / side).toInt; iz <- Math.floor(zs.min / side).toInt to Math.floor(zs.max / side).toInt) squares.getOrElseUpdate(key(ix, iz), ArrayBuffer()) += i
  }
  private val streetSide = 24.0
  private val streets = HashMap[Long, ArrayBuffer[(at: GroundPoint, street: Street)]]()
  for (street <- plan.streets if !street.isTunnel && !street.isBridge && (street.kind.isForCars || street.kind == StreetKind.Pedestrian || street.kind == StreetKind.Footway || street.kind == StreetKind.Sidewalk); i <- 0 until street.line.points.size - 1) {
    val (from, to) = (street.line.points(i), street.line.points(i + 1))
    val pieces = Math.max(1, Math.ceil((to - from).length / 8).toInt)
    for (piece <- 0 to pieces) {
      val at = from + (to - from) * (piece.toDouble / pieces)
      streets.getOrElseUpdate(key(Math.floor(at.x / streetSide).toInt, Math.floor(at.z / streetSide).toInt), ArrayBuffer()) += ((at, street))
    }
  }

  private def key(ix: Int, iz: Int): Long = ix.toLong << 32 | iz & 0xffffffffL

  /** Up to where other houses stand close before a wall, metres over the sea: minus infinity where it is free.
   *
   * @param except the number of the house of the wall
   * @param isOwn  whether parts of the same house are asked for, or others */
  def coverOf(except: Int, from: GroundPoint, to: GroundPoint, isOwn: Boolean): Double = {
    val way = to - from
    val out = way.right * (0.35 / Math.max(way.length, 1e-6))
    var least = Double.PositiveInfinity
    for (share <- HouseNeighbours.shares) {
      val at = from + way * share + out
      var most = Double.NegativeInfinity
      for (near <- squares.get(key(Math.floor(at.x / side).toInt, Math.floor(at.z / side).toInt)); i <- near) {
        val house = houses(i)
        if (i != except && house.whole == houses(except).whole == isOwn && house.minHeight < 2.5 && house.kind != BuildingKind.Canopy && feet(i) + house.eaves > most && house.shape.contains(at.x, at.z)) most = feet(i) + house.eaves
      }
      least = Math.min(least, most)
    }
    least
  }

  /** whether no other house is over a place, y over the sea */
  def isFree(except: Int, at: GroundPoint, y: Double): Boolean =
    !squares.get(key(Math.floor(at.x / side).toInt, Math.floor(at.z / side).toInt)).exists(_.exists(i => i != except && feet(i) + houses(i).height > y && houses(i).shape.contains(at.x, at.z)))

  /** the nearest that a wall looks at, no farther than some 18 m; null for a wall to a yard */
  def streetBefore(from: GroundPoint, to: GroundPoint): Street | Null = {
    val way = to - from
    val out = way.right * (1 / Math.max(way.length, 1e-6))
    val middle = (from + to) * 0.5
    val at = middle + out * 7
    var (best, least) = (null: Street | Null, 15.0)
    val (ix, iz) = (Math.floor(at.x / streetSide).toInt, Math.floor(at.z / streetSide).toInt)
    for (dx <- -1 to 1; dz <- -1 to 1; near <- streets.get(key(ix + dx, iz + dz)); one <- near) {
      val off = one.at - middle
      val before = off.x * out.x + off.z * out.z
      val distance = (one.at - at).length + (if (one.street.kind.isForCars || one.street.kind == StreetKind.Pedestrian) 0 else 5)
      if (before > 0.5 && distance < least) {
        best = one.street
        least = distance
      }
    }
    best
  }
}


private object HouseNeighbours {
  val shares: ArraySeq[Double] = ArraySeq(0.12, 0.5, 0.88)
}
