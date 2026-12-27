package me.kright.prostor.view

import me.kright.gametools.pga3d.Pga3dVector

/** The sky of a program that sets none: a high sun of 96 000 lux, 13 000 from the sky, light ground; for the exposure of EV100 15. */
object ClearNoon {
  def apply(): PlainEnvironment = new PlainEnvironment(
    sky = Radiance(2600, 4300, 7600),
    ground = Radiance(4200, 4000, 3600),
    sun = DirectionalLight(towards = Pga3dVector(0.4, 0.8, -0.45).normalizedByNorm, Illuminance(101000, 95500, 88000)))
}
