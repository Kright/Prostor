package me.kright.prostor.smoke

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}

/** a car that goes round and round, told in objects made before: what is counted is what the smoke makes */
private[smoke] final class TestCalls(motion: SmokeMotion, aside: Double) {
  private val steps = 240
  private val body = motion.body(TestDrift.box)
  private val tyre = motion.source(SmokeKind.tyre)
  private val poses: Array[Pga3dMotor] = Array.tabulate(steps) { i =>
    val angle = 2 * Math.PI * i / steps
    Pga3dTranslator.addVector(Pga3dVector(aside + 6 * Math.cos(angle), 0, 6 * Math.sin(angle))).geometric(TestDrift.yaw(-angle))
  }
  private val places: Array[Pga3dPoint] = poses.map(_.sandwich(Pga3dPoint(0.7, 0.05, -1.5)).toPointUnsafe)
  private val velocities: Array[Pga3dVector] = poses.map(_.axisZ * 9)
  private var i = 0

  def tell(): Unit = {
    body.move(poses(i), velocities(i))
    tyre.emit(places(i), velocities(i), amount = 45)
    i = (i + 1) % steps
  }
}
