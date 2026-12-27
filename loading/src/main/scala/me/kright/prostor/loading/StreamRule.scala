package me.kright.prostor.loading

/** How fine a part of a world has to be. Called beside the loop, for all parts at each plan; so one that has a state of its own keeps it for threads. */
trait StreamRule {
  /** @param distance   metres to the nearest point of the part from the way of the viewer in the next seconds, 0 inside of it; more than that where memory is short
   *  @param pixelAngle radians, of the finest display
   *  @return the metres in the world that a pixel may cover: 0 for all there is, infinite for a part that is not wanted */
  def grain(part: WorldPart, distance: Double, pixelAngle: Double): Double
}
