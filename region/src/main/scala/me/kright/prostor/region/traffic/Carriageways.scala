package me.kright.prostor.region.traffic

import me.kright.prostor.region.{GroundPoint, Street, StreetKind}

import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** Where the wheels of main streets go: nobody walks along there, and over it only where people cross. */
private final class Carriageways {
  import Carriageways.*

  private val squares = mutable.LongMap.empty[ArrayBuffer[(from: GroundPoint, to: GroundPoint, half: Double)]]
  private val reaches = mutable.LongMap.empty[Double]

  def add(street: Street): Unit = if (isMain(street)) {
    val points = street.line.points
    for (node <- street.nodes) reaches(node) = Math.max(reaches.getOrElse(node, 0.0), street.width / 2)
    for (i <- 0 until points.size - 1) {
      val (from, to, half) = (points(i), points(i + 1), street.width / 2)
      for (ix <- squareOf(Math.min(from.x, to.x) - half) to squareOf(Math.max(from.x, to.x) + half); iz <- squareOf(Math.min(from.z, to.z) - half) to squareOf(Math.max(from.z, to.z) + half))
        squares.getOrElseUpdate(codeOf(ix, iz), ArrayBuffer.empty) += ((from = from, to = to, half = half))
    }
  }

  /** half of the width of the widest through a node, 0 for none */
  def reachAt(node: Long): Double = reaches.getOrElse(node, 0.0)

  /** a metre within one */
  def isOn(at: GroundPoint): Boolean = squares.get(codeOf(squareOf(at.x), squareOf(at.z))).exists(_.exists(piece => (at - at.nearestOn(piece.from, piece.to)).length < piece.half - 1))

  def isOver(from: GroundPoint, to: GroundPoint): Boolean = {
    val steps = Math.ceil((to - from).length).toInt
    (0 to steps).exists(i => isOn(from + (to - from) * (i.toDouble / Math.max(steps, 1))))
  }
}


private object Carriageways {
  private inline val side = 32.0

  private def isMain(street: Street): Boolean = street.kind.ordinal <= StreetKind.Tertiary.ordinal && !street.isTunnel && !street.isBridge

  private def squareOf(metres: Double): Int = Math.floor(metres / side).toInt

  private def codeOf(ix: Int, iz: Int): Long = ix.toLong << 32 | iz & 0xffffffffL
}
