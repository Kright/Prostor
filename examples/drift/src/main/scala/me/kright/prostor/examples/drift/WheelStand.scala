package me.kright.prostor.examples.drift

/** How a car stands on a ground that is not level: a plane through its wheels, which follows them as fast as springs let it. */
final class WheelStand(ground: (Double, Double) => Double) {
  /** metres, of the middle of the wheels */
  var height = 0.0
  /** radians, as those of `Placement` */
  var pitch, bank = 0.0

  /** @param yaw radians to the right of +z */
  def step(x: Double, z: Double, yaw: Double, dt: Double): Unit = {
    val (sin, cos) = (Math.sin(yaw), Math.cos(yaw))
    var middle, front, left = 0.0
    var i = 0
    while (i < Roadster.wheels.size) {
      val wheel = Roadster.wheels(i)
      val under = ground(x + wheel.x * cos - wheel.z * sin, z + wheel.x * sin + wheel.z * cos)
      middle += under / 4
      front += (if (wheel.isFront) under else -under) / 2
      left += (if (wheel.x > 0) under else -under) / 2
      i += 1
    }
    val share = 1 - Math.exp(-WheelStand.quickness * dt)
    height += (middle - height) * share
    pitch += (Math.atan(front / Roadster.wheelBase) - pitch) * share
    bank += (Math.atan(left / WheelStand.track) - bank) * share
  }
}


private object WheelStand {
  /** 1/s */
  private inline val quickness = 28.0
  private inline val track = 1.5
}
