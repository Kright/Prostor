package me.kright.prostor.engine.handle

/** What a place changes by while Ctrl is held, from where the drag began; those of Blender at first.
 *
 * @param turn  radians, and of a cone from edge to edge
 * @param scale a share of the size it had */
final case class PlaceSteps(metres: Double = 1, turn: Double = Math.PI / 36, scale: Double = 0.1) derives CanEqual {
  require(metres > 0 && turn > 0 && scale > 0, s"$this: a step is above 0")

  /** while Shift is held too */
  lazy val finer: PlaceSteps = PlaceSteps(metres / 10, turn / 5, scale / 10)
}
