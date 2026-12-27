package me.kright.prostor.bench

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.sky.{Clouds, EarthSky, Heavens, Moon, Planet}

object BenchSky {
  /** The sun where a scene wants it, whatever hour that is.
   *
   * @param height radians above the horizon
   * @param aside  radians from +z to the right, which is where the scenes look
   * @param moon   of the same, null for none
   * @param clouds null for a sky without their shaders */
  def apply(height: Double, aside: Double, planet: Planet = Planet.earth, moon: Pga3dVector | Null = null, clouds: Clouds | Null = null): EarthSky = {
    new EarthSky(Heavens(sun = towards(height, aside), moon = if (moon == null) null else Moon.facing(moon, north = Pga3dVector(0, 1, 0))), planet, clouds)
  }

  def towards(height: Double, aside: Double): Pga3dVector =
    Pga3dVector(-Math.sin(aside) * Math.cos(height), Math.sin(height), Math.cos(aside) * Math.cos(height))
}
