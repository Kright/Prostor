package me.kright.prostor.smoke

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}

import scala.collection.immutable.ArraySeq

/** a car that slides round a circle, with smoke of both its rear tyres */
private[smoke] final class TestDrift(motion: SmokeMotion, radius: Double = 12, turnsInSecond: Double = 0.12, amount: Double = 45, withBody: Boolean = true) {
  val body: SmokeBody | Null = if (withBody) motion.body(TestDrift.box) else null
  val tyres: ArraySeq[SmokeSource] = ArraySeq.fill(2)(motion.source(SmokeKind.tyre))
  private var time = 0.0

  def pose: Pga3dMotor = poseAt(time)

  def advance(seconds: Double): Unit = {
    tell(seconds)
    motion.advance(seconds)
  }

  def tell(seconds: Double): Unit = {
    time += seconds
    val pose = poseAt(time)
    val velocity = (poseAt(time + 1e-4).origin - poseAt(time - 1e-4).origin) / 2e-4
    val car = body
    if (car != null) car.move(pose, velocity)
    for ((tyre, side) <- tyres.zip(ArraySeq(-0.75, 0.75))) {
      tyre.emit(pose.sandwich(Pga3dPoint(side, 0.05, -1.5)).toPointUnsafe, pose.axisZ * -3 + velocity * 0.4, amount)
    }
  }

  private def poseAt(seconds: Double): Pga3dMotor = {
    val angle = 2 * Math.PI * turnsInSecond * seconds
    Pga3dTranslator.addVector(Pga3dVector(radius * Math.cos(angle), 0, radius * Math.sin(angle))).geometric(TestDrift.yaw(-angle + 0.6))
  }
}


private[smoke] object TestDrift {
  val box: Pga3dAABB = Pga3dAABB(Pga3dPoint(-0.9, 0.2, -2.1), Pga3dPoint(0.9, 1.4, 2.1))

  /** about y, from z to x */
  def yaw(angle: Double): Pga3dRotor = Pga3dRotor.rotation(Pga3dVector(0, 0, 1), Pga3dVector(Math.sin(angle), 0, Math.cos(angle)))
}
