package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Where a [[Road]] leaves the ground: from the place of it that is nearest to one point to that nearest to the other, whatever their `y`; on a closed road the shorter way.
 *
 * @param piers   metres from one to the next, 0 for none; none stands on a road below
 * @param deck    metres from the road to the underside, 0.3 at least
 * @param rail    metres that it is high on both sides, 0 for none
 * @param isDrawn by [[Roads]]; else the land has the deck, and what is seen is a model of yours */
final case class Bridge(from: Pga3dPoint, to: Pga3dPoint, piers: Double = 20, deck: Double = 0.8, rail: Double = 1, isDrawn: Boolean = true) derives CanEqual {
  require(from.x != to.x || from.z != to.z, s"a bridge from $from to the same place")
  require(piers >= 0 && deck >= 0.3 && rail >= 0, s"a bridge with piers each $piers m, a deck of $deck m and a rail of $rail m: 0.3 m of deck at least")
}


object Bridge {
  /** Those that a road would want on a land, to be looked at and kept in its `bridges`: where it is `deeper` metres over the ground, from half of that on one side to half on the other or two of it farther, whichever is nearer.
   * Those nearer than 30 m to each other are one, and none is shorter than 12. */
  def over(land: Land, road: Road, deeper: Double = 4): ArraySeq[Bridge] = {
    require(deeper > 0, s"bridges $deeper m over the land")
    val line = land.withRoads(road.copy(bridges = ArraySeq.empty)).roadLines.last
    val steps = Math.ceil(line.length / step).toInt
    val high = Array.tabulate(steps + 1) { i =>
      val at = line.point(Math.min(i * step, line.length))
      at.y - land.height(at.x, at.z)
    }
    val found = ArrayBuffer.empty[(Int, Int)]
    var i = 0
    while (i <= steps) {
      if (high(i) < deeper) i += 1 else {
        // a low dam that goes on and on is no bridge
        val more = Math.ceil(2 * deeper / step).toInt
        val from = Math.max(high.lastIndexWhere(_ < deeper / 2, i) + 1, i - more)
        val deep = high.indexWhere(_ < deeper, i)
        val after = high.indexWhere(_ < deeper / 2, i)
        val to = if (deep < 0) steps else Math.min(if (after < 0) steps else after - 1, deep + more)
        if (found.nonEmpty && (from - found.last._2) * step < apart) found(found.length - 1) = (found.last._1, to) else found += ((from, to))
        i = to + 1
      }
    }
    // around the beginning of a closed road it is one
    if (road.isClosed && found.length > 1 && (found.head._1 + steps - found.last._2) * step < apart) {
      val (from, _) = found.remove(found.length - 1)
      found(0) = (from, found(0)._2)
    }
    ArraySeq.from(for ((from, to) <- found if (to - from + (if (to < from) steps else 0)) * step >= shortest)
      yield Bridge(line.point(Math.min(from * step, line.length)), line.point(Math.min(to * step, line.length))))
  }

  /** metres */
  private inline val step = 1.0
  private inline val apart = 30.0
  private inline val shortest = 12.0
}
