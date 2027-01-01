package me.kright.prostor.region

/** @param id        a number that no other has: what is drawn by lot follows from it, so it is always the same
 * @param line      goes on whole beyond the border of the cell, to the first point out of [[RegionCell.margin]]
 * @param nodes     of its points; streets that have one in common meet there, and a [[RegionSpot]] with it for an id stands there
 * @param width     of the carriageway from kerb to kerb, metres, with cars that stand in it; of the path if it is none
 * @param lanes     in both directions together, 0 for a path
 * @param isOneWay  cars go as the line goes
 * @param sidewalk  on which sides pavement belongs to it; none where it is a line of its own
 * @param layer     over or under others that it crosses, 0 on the ground
 * @param isPassage through a house, or under an arcade
 * @param lanesBackward of [[lanes]], those against the line; 0 for half of them
 * @param hasLaneMarks  whether there is paint between lanes; null if it is not known: [[hasMarkedLanes]]
 * @param isMotorroad   for cars alone, as a motorway is
 * @param speedLimit    m/s, 0 for what is usual there
 * @param parkingLeft   and `parkingRight`: cars at the kerb. Both null if it is not known, and then it is guessed by the width
 * @param crossing      the paint of a [[StreetKind.Crossing]]; null for a zebra over a main street and none over a lesser one
 * @param bridge        how it is built, if it is one; null for what is told by an [[RegionArea]] around it, else beams
 * @param isRoundabout  a part of a ring: who goes round it goes before who comes to it
 * @param name          trees along streets of one name are alike
 * @param tags          whatever else its source tells, for a program: nothing here reads them */
final case class Street(id: Long, line: GroundLine, nodes: Array[Long], kind: StreetKind, width: Double, lanes: Int, isOneWay: Boolean = false, sidewalk: StreetSides = StreetSides.None,
                        surface: StreetSurface = StreetSurface.Asphalt, layer: Int = 0, isBridge: Boolean = false, isTunnel: Boolean = false, isPassage: Boolean = false, access: StreetAccess = StreetAccess.Everybody,
                        lanesBackward: Int = 0, hasLaneMarks: Boolean | Null = null, isMotorroad: Boolean = false, speedLimit: Double = 0, parkingLeft: StreetParking | Null = null, parkingRight: StreetParking | Null = null,
                        crossing: CrossingPaint | Null = null, bridge: BridgeStructure | Null = null, isRoundabout: Boolean = false, name: String = "", tags: Map[String, String] = Map.empty) {
  /** how many lanes go against the line */
  def lanesAgainst: Int = if (isOneWay) 0 else if (lanesBackward > 0 && lanesBackward < lanes) lanesBackward else lanes / 2

  /** Whether cars keep to lanes of [[laneWidth]] around [[lanesMiddle]], with lines between them where it can be painted; else they share what those who stand leave, and there is no line.
   * Where nobody tells, a residential street of one lane each way has none. */
  def hasMarkedLanes: Boolean = lanes > 1 && kind != StreetKind.LivingStreet && (isOneWay || width >= 5.4) && {
    val told = hasLaneMarks
    if (told == null) kind != StreetKind.Residential || lanes > 2 || isOneWay else told
  }

  def laneWidth: Double = {
    val room = width - standing(parkingLeft) - standing(parkingRight)
    if (room > lanes * 3.7) 3.1 else Math.min(room - 0.5, lanes * 3.6) / lanes
  }

  /** Metres to the right of its line: not 0 where the map tells of cars that stand at one kerb alone, or take more room there. */
  def lanesMiddle: Double = (standing(parkingLeft) - standing(parkingRight)) / 2

  /** metres that lanes leave to who stands at a kerb; none if they would be too narrow then */
  private def standing(how: StreetParking | Null): Double = {
    def widthOf(one: StreetParking | Null): Double = if (one == null) 0 else one.width
    if (width - widthOf(parkingLeft) - widthOf(parkingRight) < lanes * 2.7) 0 else widthOf(how)
  }
}


object Street {
  /** What is usual for its kind, but for what one tells; the rest, as parking or a surface, one sets by `copy`. It meets the streets that go through the same points, and by [[Region.of]] all that it crosses on its layer.
   *
   * @param line   [[GroundLine.of]] makes it of points, [[GroundLine.curved]] with bends
   * @param width  0 for the usual one
   * @param bridge what carries it, if it is one: then it is on layer 1, and nothing under it meets it. A bridge is a street of its own, from bank to bank, and goes on in others that begin where it ends
   * @param id     less than 0 for one that is made of its points */
  def of(line: GroundLine, kind: StreetKind = StreetKind.Residential, width: Double = 0, isOneWay: Boolean = false, bridge: BridgeStructure | Null = null, name: String = "", id: Long = -1): Street =
    Street(if (id < 0) RegionId.of(line.points) else id, line, RegionId.nodesOf(line), kind, if (width > 0) width else kind.usualWidth(isOneWay), kind.usualLanes(isOneWay), isOneWay, kind.usualSidewalk, kind.usualSurface,
      layer = if (bridge == null) 0 else 1, isBridge = bridge != null, bridge = bridge, name = name)
}
