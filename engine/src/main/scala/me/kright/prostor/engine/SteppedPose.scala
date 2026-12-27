package me.kright.prostor.engine

import me.kright.gametools.pga3d.Pga3dMotor

/** A pose that changes in steps and is shown between the last two of them, so it moves evenly at any rate of frames. */
final class SteppedPose(start: Pga3dMotor) {
  private var before = start
  private var last = start

  /** of the last step */
  def now: Pga3dMotor = last

  /** at the end of a step; a normalized motor */
  def step(next: Pga3dMotor): Unit = {
    before = last
    last = next
  }

  /** there without a way to it: a car put back on the road */
  def jump(to: Pga3dMotor): Unit = {
    before = to
    last = to
  }

  /** @param share [[FixedStep.share]] */
  def at(share: Double): Pga3dMotor = before.slerp(last, share)
}
