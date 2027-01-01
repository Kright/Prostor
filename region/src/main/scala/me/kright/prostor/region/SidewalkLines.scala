package me.kright.prostor.region

/** Pavements that are lines of their own, each a [[StreetKind.Sidewalk]]: the street beside it has none on that side then. */
final class SidewalkLines(lines: IterableOnce[GroundLine]) {
  private val pavements = new PlaceIndex(lines.iterator.map(_.toJts))(_.getEnvelopeInternal.nn)

  /** those of `sides` that no line goes along, by a look to both sides from the middle of each piece of a street
   *
   * @param width of the street, metres */
  def sidesWithout(sides: StreetSides, street: GroundLine, width: Double): StreetSides = {
    if (sides == StreetSides.None) return sides
    var (left, right) = (0.0, 0.0)
    for (i <- 0 until street.points.size - 1) {
      val (from, to) = (street.points(i), street.points(i + 1))
      val way = to - from
      val middle = (from + to) * 0.5
      val aside = way.right * ((width / 2 + 8) / way.length)
      if (isAcross(middle, middle + aside)) right += way.length
      if (isAcross(middle, middle - aside)) left += way.length
    }
    StreetSides.of(hasLeft = sides.hasLeft && left < street.length * 0.4, hasRight = sides.hasRight && right < street.length * 0.4)
  }

  private def isAcross(from: GroundPoint, to: GroundPoint): Boolean = {
    val near = pavements.near(Jts.box(from, to))
    near.nonEmpty && {
      val across = Jts.factory.createLineString(Array(Jts.coordinate(from), Jts.coordinate(to))).nn
      near.exists(_.intersects(across))
    }
  }
}
