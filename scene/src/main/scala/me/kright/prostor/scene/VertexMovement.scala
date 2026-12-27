package me.kright.prostor.scene

/** Moves the vertices of a [[MaterialType]] in all passes: leaves in the wind, a flag.
 *
 * @param glsl  `vec3 moved(VertexPoint at, P own)`, the new place; the normal stays
 * @param reach how far at most, metres: an object is culled by a sphere so much larger
 * @param movesShadow its shadow is drawn anew each frame, as that of all that moves. False for what is many, a forest: its shadow stands as
 *                    it was when a map was last drawn there */
final case class VertexMovement(glsl: String, reach: Double, movesShadow: Boolean = true) {
  require(reach > 0 && reach < Double.PositiveInfinity, s"vertices that move by $reach metres at most")
}
