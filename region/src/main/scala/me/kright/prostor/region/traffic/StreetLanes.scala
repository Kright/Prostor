package me.kright.prostor.region.traffic

import me.kright.prostor.region.site.Chance
import me.kright.prostor.region.{RoadMarks, Street, StreetKind, StreetParking}


/** How the width of a carriageway is shared by cars that stand and cars that drive; metres to the right of the line of the street, as it goes.
 *
 * @param standingLeft  0 if none stand there, else the width of their strip
 * @param forward       the middle of each lane of those who go as the line goes
 * @param backward      of the others */
final class StreetLanes(val standingLeft: Double, val standingRight: Double, val forward: Array[Double], val backward: Array[Double]) {
  /** metres from the line of the street to the middle of the outermost lane */
  def reach: Double = Math.max(forward.map(Math.abs).maxOption.getOrElse(0.0), backward.map(Math.abs).maxOption.getOrElse(0.0))
}


object StreetLanes {
  val none: StreetLanes = new StreetLanes(standingLeft = 0, standingRight = 0, forward = Array.empty, backward = Array.empty)
  /** of a track for trams */
  val ofTrack: StreetLanes = new StreetLanes(standingLeft = 0, standingRight = 0, forward = Array(0.0), backward = Array.empty)

  private val strip = StreetParking.Along.width

  /** @param isLeftHand whether they drive on the left there */
  def of(street: Street, isLeftHand: Boolean): StreetLanes = if (street.hasMarkedLanes) marked(street, isLeftHand) else {
    val (left, right) = standing(street)
    val half = street.width / 2
    val (from, to) = (-half + left, half - right)
    val room = to - from
    if (street.isOneWay) new StreetLanes(left, right, forward = lanes(from, to, Math.max(1, Math.min(street.lanes, (room / 2.6).toInt))), backward = Array.empty)
    else {
      val each = Math.max(1, Math.min(street.lanes / 2, (room / 5.2).toInt))
      val middle = (from + to) / 2
      // where two hardly pass each other they keep to the edges
      val (rightOnes, leftOnes) = (lanes(Math.min(middle, to - 2.0), to, each), lanes(from, Math.max(middle, from + 2.0), each))
      if (isLeftHand) new StreetLanes(left, right, forward = leftOnes, backward = rightOnes) else new StreetLanes(left, right, forward = rightOnes, backward = leftOnes)
    }
  }

  /** those who stand have what is left at the edges */
  private def marked(street: Street, isLeftHand: Boolean): StreetLanes = {
    val count = street.lanes
    val lane = street.laneWidth
    val back = street.lanesAgainst
    val all = Array.tabulate(count)(i => street.lanesMiddle + (i + 0.5 - count / 2.0) * lane)
    val (left, right) = standing(street)
    val room = street.width / 2 - count * lane / 2
    def ifFits(strip: Double, room: Double): Double = if (strip < room + 0.2) strip else 0
    val (atLeft, atRight) = (ifFits(left, room + street.lanesMiddle), ifFits(right, room - street.lanesMiddle))
    if (isLeftHand && !street.isOneWay) new StreetLanes(atLeft, atRight, forward = all.take(count - back), backward = all.drop(count - back))
    else new StreetLanes(atLeft, atRight, forward = all.drop(back), backward = all.take(back))
  }

  private def lanes(from: Double, to: Double, count: Int): Array[Double] = Array.tabulate(count)(i => from + (to - from) * (i + 0.5) / count)

  /** nobody on a bridge, in a tunnel or a passage */
  private def standing(street: Street): (Double, Double) = if (street.isBridge || street.isTunnel || street.isPassage) (0, 0) else {
    val (left, right) = (street.parkingLeft, street.parkingRight)
    if (left != null || right != null) {
      def widthOf(how: StreetParking | Null): Double = if (how == null) 0 else how.width
      val (ofLeft, ofRight) = (widthOf(left), widthOf(right))
      if (street.width - ofLeft - ofRight >= 2.6) (ofLeft, ofRight) else (0, 0)
    } else street.kind match {
      case StreetKind.Residential | StreetKind.Tertiary | StreetKind.Secondary =>
        val needed = if (street.isOneWay) 2.9 else if (street.kind == StreetKind.Residential) 3.85 else 5.6
        val sides = Math.clamp(((street.width - needed) / strip).toLong, 0, 2)
        val isLeft = Chance.of(street.id, "standing side") < 0.5
        (if (sides == 2 || sides == 1 && isLeft) strip else 0, if (sides == 2 || sides == 1 && !isLeft) strip else 0)
      case _ => (0, 0)
    }
  }
}
