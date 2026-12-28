package me.kright.prostor.nature.ground

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.nature.Land

/** Where the land is seen from, and how it moves. */
private[nature] final class GroundEye(land: Land) {
  var x, z = 0.0
  /** metres a second */
  var speedX, speedZ = 0.0
  /** metres to the ground nearest to the eye, about: from high up no place of it is near. Slow, so a crest under the eye is no leap */
  var lift = 0.0
  private var isNew = true

  def follow(place: Pga3dPoint, dt: Double, isAtOnce: Boolean): Unit = {
    val asked = liftAt(place)
    if (isNew || isAtOnce || Math.hypot(place.x - x, place.z - z) > GroundEye.jump) {
      speedX = 0
      speedZ = 0
      lift = asked
      isNew = false
    } else if (dt > 0) {
      val share = 1 - Math.exp(-dt / GroundEye.calm)
      speedX += ((place.x - x) / dt - speedX) * share
      speedZ += ((place.z - z) / dt - speedZ) * share
      lift += (asked - lift) * share
    }
    x = place.x
    z = place.z
  }

  /** places around it, near and far by turns, as the eye is high */
  private def liftAt(place: Pga3dPoint): Double = {
    val height = place.y - land.height(place.x, place.z)
    var least = height
    if (height > GroundEye.low) {
      var i = 0
      while (i < 8) {
        val radius = height * (if (i % 2 == 0) 0.35 else 0.7)
        val angle = i * Math.PI / 4
        val beside = place.y - land.height(place.x + radius * Math.cos(angle), place.z + radius * Math.sin(angle))
        least = Math.min(least, Math.max(radius, beside))
        i += 1
      }
    }
    Math.max(least, 0)
  }
}


private[nature] object GroundEye {
  /** metres in one frame: no motion, but another place */
  private inline val jump = 50.0
  /** seconds */
  private inline val calm = 0.15
  /** metres: below that nothing is left out for the height */
  private inline val low = 10.0
}
