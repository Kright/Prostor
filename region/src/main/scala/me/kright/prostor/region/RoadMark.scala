package me.kright.prostor.region

/** A piece of paint on a street: four corners, counterclockwise as seen from above, flat on whatever lies there. */
final case class RoadMark(a: GroundPoint, b: GroundPoint, c: GroundPoint, d: GroundPoint, isYellow: Boolean)


object RoadMark {
  /** along a way, `half` to each side of it */
  def band(from: GroundPoint, to: GroundPoint, half: Double, isYellow: Boolean = false): RoadMark = {
    val way = to - from
    val aside = way.right * (half / Math.max(way.length, 1e-9))
    RoadMark(from + aside, to + aside, to - aside, from - aside, isYellow)
  }
}
