package me.kright.prostor.model

import me.kright.gametools.pga3d.Pga3dVector

import scala.util.Random

object TestDirections {
  def random(random: Random): Pga3dVector =
    Pga3dVector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm

  /** exact for small angles, unlike the arc cosine of the dot product */
  def angle(a: Pga3dVector, b: Pga3dVector): Double =
    Math.atan2(Pga3dVector.crossRightHanded(a, b).norm, a.antiDot(b).i)
}
