package me.kright.prostor.view

import me.kright.gametools.pga3d.Pga3dVector

/** The sun or the moon.
 *
 * @param towards     to the light, a unit vector
 * @param illuminance of a surface that faces it, below the air */
final case class DirectionalLight(towards: Pga3dVector, illuminance: Illuminance) derives CanEqual {
  require(Math.abs(towards.norm - 1) < 1e-6, s"the direction to a light is a unit vector: $towards")
}
