package me.kright.prostor.light

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.Illuminance

/** The rainbow at the edge of a beam behind a lens of polycarbonate, which bends blue more than red: over a sharp cutoff blue and violet, under it yellow. Give
 * `candela` and `color` to a [[Beam]].
 *
 * @param plain candela without the rainbow, by a unit vector in the axes of the lamp
 * @param bend  radians by which the lens turns light at its upper and lower edge: 0.35 makes blue 0.6 degrees high */
final class ProjectorLens(plain: Pga3dVector => Double, bend: Double = 0.35) {
  require(bend >= 0 && bend < 1.5, s"a lens that bends light by $bend radians")

  def candela(way: Pga3dVector): Double = {
    val light = through(way)
    Illuminance.luminance(light.x, light.y, light.z)
  }

  def color(way: Pga3dVector): LampColor = {
    val light = through(way)
    if (light.x + light.y + light.z > 0) LampColor.like(light.x, light.y, light.z) else LampColor.white
  }

  /** red, green and blue */
  private def through(way: Pga3dVector): Pga3dVector = {
    Pga3dVector(mean(way, ProjectorLens.red), mean(way, ProjectorLens.green), mean(way, ProjectorLens.blue))
  }

  /** over the height of a round lens: its lower half bends light up, and one that is bent more comes from below */
  private def mean(way: Pga3dVector, more: Double): Double = if (way.z <= 0) 0 else {
    var sum, weights = 0.0
    for (i <- 0 until ProjectorLens.strips) {
      val height = (2 * i + 1.0) / ProjectorLens.strips - 1
      val turn = bend * height * more
      val weight = Math.sqrt(1 - height * height)
      sum += weight * plain(Pga3dVector(way.x, way.y * Math.cos(turn) + way.z * Math.sin(turn), way.z * Math.cos(turn) - way.y * Math.sin(turn)))
      weights += weight
    }
    sum / weights
  }
}


private object ProjectorLens {
  private inline val strips = 12
  // by how much more it is bent than light of 549 nm, a share of all: DESIGN.md, 4
  private inline val red = -0.0124
  private inline val green = 0.0044
  private inline val blue = 0.0331
}
