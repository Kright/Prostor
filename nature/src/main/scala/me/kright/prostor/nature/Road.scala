package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint

import scala.collection.immutable.ArraySeq

/** A smooth line on a [[Land]] through two points or more, which the land is levelled to. Its curvature has no steps.
 *
 * @param width      metres
 * @param isPaved    asphalt, else earth
 * @param hasLines   of paint on asphalt, of wheels in earth
 * @param autoHeight as high as the land along it, evened, whatever `y` of the points is; else through the points as they are
 * @param isClosed   from the last point back to the first
 * @param bank       metres beside it in which the land comes back to its own, more where the road is far over the land or under it: no steeper than earth lies.
 *                   With `autoHeight` the height is evened over twice as many along it
 * @param bridges    where it leaves the ground; none may lie on another of the same road
 * @param tilt       to its sides */
final case class Road(points: ArraySeq[Pga3dPoint], width: Double, isPaved: Boolean, hasLines: Boolean, autoHeight: Boolean = true, isClosed: Boolean = false, bank: Double = 25,
                      bridges: ArraySeq[Bridge] = ArraySeq.empty, tilt: RoadTilt = RoadTilt.Level) derives CanEqual {
  {
    val places = points.map(_.copy(y = 0))
    require(places.distinct.length >= (if (isClosed) 3 else 2), s"a road through ${places.distinct.length} places: two at least, three for a closed one")
    require(places.indices.tail.forall(i => places(i) != places(i - 1)) && (!isClosed || places.head != places.last), "a road through a place twice in a row; a closed one comes back to the first by itself")
  }
  require(width > 0 && width <= Road.widest, s"a road $width m wide, ${Road.widest} at most")
  tilt match {
    case RoadTilt.Level =>
    case RoadTilt.ForSpeed(speed, most) => require(speed > 0 && most >= 0 && most <= RoadTilt.steepest, s"a tilt for $speed m/s of $most radians at most, ${RoadTilt.steepest} is the end")
    case RoadTilt.OfPoints(angles) =>
      require(angles.length == points.length, s"a tilt at ${angles.length} points of a road through ${points.length}")
      require(angles.forall(Math.abs(_) <= RoadTilt.steepest), s"a tilt of ${angles.mkString(", ")} radians, ${RoadTilt.steepest} at most")
  }
  require(bank > 0, s"a road with a bank of $bank m")
}


object Road {
  /** metres */
  inline val widest = 60.0

  def dirt(points: Array[Pga3dPoint], width: Double = 4.4, autoHeight: Boolean = true, isClosed: Boolean = false, bank: Double = 25, bridges: ArraySeq[Bridge] = ArraySeq.empty, tilt: RoadTilt = RoadTilt.Level): Road =
    Road(ArraySeq.from(points), width, isPaved = false, hasLines = true, autoHeight, isClosed, bank, bridges, tilt)

  def asphalt(points: Array[Pga3dPoint], width: Double = 7, autoHeight: Boolean = true, lines: Boolean = true, isClosed: Boolean = false, bank: Double = 25, bridges: ArraySeq[Bridge] = ArraySeq.empty, tilt: RoadTilt = RoadTilt.Level): Road =
    Road(ArraySeq.from(points), width, isPaved = true, hasLines = lines, autoHeight, isClosed, bank, bridges, tilt)

  /** for feet */
  def path(points: Array[Pga3dPoint], width: Double = 1.4, autoHeight: Boolean = true, isClosed: Boolean = false, bank: Double = 3, bridges: ArraySeq[Bridge] = ArraySeq.empty, tilt: RoadTilt = RoadTilt.Level): Road =
    Road(ArraySeq.from(points), width, isPaved = false, hasLines = false, autoHeight, isClosed, bank, bridges, tilt)
}
