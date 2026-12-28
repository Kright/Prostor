package me.kright.prostor.nature.road

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

import scala.collection.immutable.ArraySeq

/** The line of a road on the map: a polynomial of the fifth degree from each point to the next, with a heading and a bend at each point that both its sides share, so the curvature has no steps.
 * They follow from the point and its two neighbours: points in one line give a straight piece, and one that is moved moves two pieces to each side of it.
 *
 * @param through of a closed road without the first one again; `y` is not looked at */
private[nature] final class RoadCurve(through: ArraySeq[Pga3dPoint], isClosed: Boolean) {
  import RoadCurve.*

  private val n = through.length
  val spans: Int = if (isClosed) n else n - 1
  private val chords: Array[Pga3dVector] = Array.tabulate(spans) { i =>
    val (from, to) = (through(i), through((i + 1) % n))
    Pga3dVector(to.x - from.x, 0, to.z - from.z)
  }
  /** radians to the left from the chord that comes to each point, and to the one that goes on */
  private val turns: Array[(Double, Double)] = Array.tabulate(n) { i =>
    if (isEnd(i)) (0.0, 0.0) else {
      val (coming, going) = (chords(Math.floorMod(i - 1, spans)), chords(i))
      val turn = angle(coming, going)
      // a longer chord is left to be the straighter one: its share of the turn goes by 1 / sqrt of its length
      val share = 1 / (1 + Math.sqrt(coming.norm / going.norm))
      val most = 0.5 * Math.PI
      val first = Math.copySign(Math.clamp(share * Math.abs(turn), Math.max(Math.abs(turn) - most, 0), most), turn)
      (first, turn - first)
    }
  }
  /** 1 by the radius at each point, positive to the left: between those of the arcs that leave it so to its two neighbours */
  private val bends: Array[Double] = Array.tabulate(n) { i =>
    if (isEnd(i)) 0 else {
      val (coming, going) = turns(i)
      Math.copySign(2 * Math.sqrt(Math.sin(coming) * Math.sin(going) / (chords(Math.floorMod(i - 1, spans)).norm * chords(i).norm)), coming)
    }
  }

  /** @param t of the way from the point `span` to the next one, 0 to 1 */
  def at(span: Int, t: Double): Pga3dPoint = {
    val (from, chord) = (through(span), chords(span))
    val next = (span + 1) % n
    // radians to the left of the chord; an end is what makes the piece symmetric
    val leaving = if (!isEnd(span)) -turns(span)._2 else if (isEnd(next)) 0 else -turns(next)._1
    val coming = if (!isEnd(next)) turns(next)._1 else -leaving
    val (bend, nextBend) = (if (isEnd(span)) bends(next) else bends(span), if (isEnd(next)) bends(span) else bends(next))
    // as long as an arc that turns so much
    val most = Math.max(Math.abs(leaving), Math.abs(coming))
    val metres = chord.norm * (if (most < 1e-4) 1 else most / Math.sin(most))
    val (way, nextWay) = (turned(chord, leaving) * (metres / chord.norm), turned(chord, coming) * (metres / chord.norm))
    val (pull, nextPull) = (left(way) * (bend * metres), left(nextWay) * (nextBend * metres))

    val (t2, t3) = (t * t, t * t * t)
    val (t4, t5) = (t2 * t2, t2 * t3)
    val gone = chord * (10 * t3 - 15 * t4 + 6 * t5) + way * (t - 6 * t3 + 8 * t4 - 3 * t5) + nextWay * (-4 * t3 + 7 * t4 - 3 * t5) +
      pull * (0.5 * t2 - 1.5 * t3 + 1.5 * t4 - 0.5 * t5) + nextPull * (0.5 * t3 - t4 + 0.5 * t5)
    Pga3dPoint(from.x + gone.x, 0, from.z + gone.z)
  }

  private def isEnd(i: Int): Boolean = !isClosed && (i == 0 || i == n - 1)
}


private object RoadCurve {
  /** from one way to another, positive to the left */
  private def angle(from: Pga3dVector, to: Pga3dVector): Double = Math.atan2(from.z * to.x - from.x * to.z, from.x * to.x + from.z * to.z)

  private def left(way: Pga3dVector): Pga3dVector = Pga3dVector(way.z, 0, -way.x)

  private def turned(way: Pga3dVector, angle: Double): Pga3dVector = way * Math.cos(angle) + left(way) * Math.sin(angle)
}
