package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange

import scala.util.hashing.byteswap64

/** Numbers for things that come without one, by where they are: the same in every run, and not those of small numbers or of a map. */
object RegionId {
  /** of a node of a street: places that are the same to a millimetre have the same one */
  def at(place: GroundPoint): Long = {
    def steps(metres: Double): Long = Math.rint(metres * Jts.steps).toLong & 0x7fffffff

    1L << 62 | steps(place.x) << 31 | steps(place.z)
  }

  def nodesOf(line: GroundLine): Array[Long] = Array.tabulate(line.points.size)(i => at(line.points(i)))

  /** of a thing with these points */
  def of(points: FlatArray[GroundPoint]): Long = {
    var id = points.size.toLong
    for (i <- FastRange(points.size)) id = byteswap64(id) ^ at(points(i))
    3L << 61 | byteswap64(id) >>> 3
  }
}
