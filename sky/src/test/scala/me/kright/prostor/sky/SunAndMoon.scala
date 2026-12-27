package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector

/** the sun and the moon of a sky by hand, one without the other */
extension (sky: SkyEnvironment) {
  def sun: Pga3dVector = sky.heavens.sun

  def sun_=(towards: Pga3dVector): Unit = sky.heavens = sky.heavens.copy(sun = towards)

  def moon: Pga3dVector | Null = sky.heavens.towardsMoon

  def moon_=(towards: Pga3dVector | Null): Unit = {
    sky.heavens = sky.heavens.copy(moon = if (towards == null) null else Moon.facing(towards, north = Pga3dVector(0.3, 0.9, -0.2)))
  }
}
