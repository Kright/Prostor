package me.kright.prostor.examples

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.SteppedPose
import me.kright.prostor.model.Placement
import me.kright.prostor.view.Radiance

import scala.collection.immutable.ArraySeq

/** The physics of the example: a ball that falls on a floor at 0 and jumps, beside two that lie. */
final class BouncingBall(startHeight: Double) {
  private val radius = 0.7
  private var height = startHeight
  private var speed = 0.0
  private val pose = new SteppedPose(Placement.at(0, height, 0).pose)

  /** @param dt seconds */
  def step(dt: Double): Unit = {
    speed -= 9.81 * dt
    height += speed * dt
    if (height < radius && speed < 0) speed = -speed
    pose.step(Placement.at(0, height, 0).pose)
  }

  /** @param share between the last two steps */
  def spheres(share: Double): ArraySeq[Sphere] = ArraySeq(
    Sphere(pose.at(share).origin, radius, Radiance(0.8, 0.16, 0.08), roughness = 0.35),
    Sphere(Pga3dPoint(2.2, 1, 1), radius = 1, Radiance(0.8, 0.8, 0.8), roughness = 0.9),
    Sphere(Pga3dPoint(-2.2, 1, 1), radius = 1, Radiance(1.0, 0.78, 0.34), roughness = 0.2, isMetal = true),
    Sphere(Pga3dPoint(0, -1000, 0), radius = 1000, Radiance(0.2, 0.22, 0.18), roughness = 1))
}
