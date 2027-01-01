package me.kright.prostor.region.surface

/** One who is pushed out of walls: a circle on the map, at a height. */
private[region] final class PushedPlace(var x: Double, val y: Double, var z: Double, val radius: Double) {
  /** to `least` metres from what is in the way, if it is nearer
   *
   * @param byX from that to here, `far` metres in all */
  def away(byX: Double, byZ: Double, far: Double, least: Double): Unit =
    if (far < least) {
      if (far > 1e-9) {
        x += byX * (least / far - 1)
        z += byZ * (least / far - 1)
      }
      else x += least
    }
}


private[region] object PushedPlace {
  /** metres over who is pushed: what begins higher is not in the way */
  inline val under = 1.0
}
