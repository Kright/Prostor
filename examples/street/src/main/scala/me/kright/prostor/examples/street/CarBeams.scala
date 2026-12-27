package me.kright.prostor.examples.street

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.light.{Beam, Lamp, LampColor}

/** The lamps of a car, whatever car it is: dipped headlamps that keep to the right, and those behind when it brakes. */
object CarBeams {
  val low: Lamp = Lamp(Beam.picture(lowBeam, width = 1.4, height = 0.68, columns = 512), LampColor.ofKelvin(4300), reach = 120)
  val brake: Lamp = Lamp(Beam.around(brakeBeam), LampColor.like(1, 0.03, 0.02))

  /** Candela under a line that rises to the side of the road, brightest just under it. Above it is the little by which others see the car. */
  private def lowBeam(way: Pga3dVector): Double = {
    val (aside, up) = (way.x / way.z, way.y / way.z)
    val line = -0.01 + 0.27 * Math.clamp(-aside, 0.0, 0.15)
    val under = line - up
    val ahead = 24_000 * Math.exp(-Math.pow(aside / 0.17, 2) - under / 0.07)
    val around = 3500 * Math.exp(-Math.pow(aside / 0.5, 2) - under / 0.16)
    val stray = 300 * Math.exp(-Math.pow(aside / 0.5, 2))
    (stray + smooth(under / 0.012) * (ahead + around)) * smooth((0.84 - Math.abs(aside)) / 0.2) * smooth((0.35 + up) / 0.2)
  }

  /** Candela when it brakes, of the 60 to 185 that rules allow ahead of the lens; a tail lamp has 4 to 12. Little goes down to the road. */
  private def brakeBeam(way: Pga3dVector): Double = {
    val towards = Math.exp(-Math.pow(way.x / 0.35, 2) - Math.pow(way.y / 0.17, 2))
    (79 * towards + 1) * smooth(way.z / 0.2)
  }

  /** from 0 to 1 while `x` goes there */
  def smooth(x: Double): Double = {
    val share = Math.clamp(x, 0.0, 1.0)
    share * share * (3 - 2 * share)
  }
}
