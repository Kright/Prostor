package me.kright.prostor.examples

import me.kright.gametools.pga3d.Pga3dMotor

/** what the README of the engine calls so */
trait TestGhost {
  def poseAt(step: Int): Pga3dMotor
}
