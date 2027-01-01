package me.kright.prostor.region.ground

import me.kright.prostor.region.{GroundPoint, Jts, PlaceIndex, Street}

import scala.collection.immutable.ArraySeq

/** The street that a place belongs to: of those over it the greatest, else the nearest one within some metres. */
private[region] final class StreetFinder(streets: ArraySeq[Street], reach: Double) {
  private val pieces = new PlaceIndex(for (street <- streets; points = street.line.points; i <- 0 until points.size - 1) yield new StreetPiece(street, points(i), points(i + 1)))(piece => {
    val box = Jts.box(piece.a, piece.b)
    box.expandBy(piece.street.width / 2 + reach)
    box
  })

  def at(place: GroundPoint): Street | Null = {
    var best: Street | Null = null
    var bestOut = Double.PositiveInfinity
    for (piece <- pieces.near(place)) {
      val out = Math.max(0, piece.distance(place) - piece.street.width / 2)
      val isBetter = out < bestOut || out == bestOut && isGreater(piece.street, best.nn)
      if (isBetter) {
        best = piece.street
        bestOut = out
      }
    }
    best
  }

  private def isGreater(a: Street, b: Street): Boolean = a.kind.ordinal < b.kind.ordinal || a.kind == b.kind && a.id < b.id
}


private final class StreetPiece(val street: Street, val a: GroundPoint, val b: GroundPoint) {
  def distance(place: GroundPoint): Double = (place - place.nearestOn(a, b)).length
}
