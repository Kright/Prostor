package me.kright.prostor.scene

/** Moves the vertices of a [[MaterialType]] in all passes: leaves in the wind, a flag.
 *
 * @param glsl  `vec3 moved(VertexPoint at, P own)`, the new place. With `inout VertexPoint at` it may set the normal, the uv and the colour too
 * @param reach how far at most, metres: an object is culled by a sphere so much larger
 * @param movesShadow its shadow is drawn anew each frame, as that of all that moves. False for what is many, a forest: its shadow stands as
 *                    it was when a map was last drawn there
 * @param givesHeight a mesh is flat and the shader gives it hills: its box is room for them, and how high a thing is where its place is */
final case class VertexMovement(glsl: String, reach: Double, movesShadow: Boolean = true, givesHeight: Boolean = false) {
  require(reach > 0 && reach < Double.PositiveInfinity, s"vertices that move by $reach metres at most")
}
