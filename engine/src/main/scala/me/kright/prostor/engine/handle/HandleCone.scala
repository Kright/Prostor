package me.kright.prostor.engine.handle

/** The light of a thing that shines along its +z, for the ball of [[PlaceHandles]] that opens it.
 *
 * @param angle  radians from the axis to the edge, π for all around
 * @param length metres of the edge, along it: there the ball is, or beyond the arrows if they are larger */
final case class HandleCone(angle: Double, length: Double) derives CanEqual


object HandleCone {
  given CanEqual[HandleCone | Null, Null] = CanEqual.derived
}
