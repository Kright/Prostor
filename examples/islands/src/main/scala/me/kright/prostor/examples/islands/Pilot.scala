package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.Pga3dVector

/** Flies a plane where one looks: banks towards it and pulls, and levels the wings when the nose is there. On its wheels the plane goes there by the pedals. */
object Pilot {
  /** @param look a direction, not straight up or down */
  def stick(flight: Flight, look: Pga3dVector, throttle: Double): Stick = {
    val (up, right) = (flight.pose.axisY, -flight.pose.axisX)
    val levelRight = Pga3dVector(-look.z, 0, look.x).normalizedByNorm
    val (offUp, offRight) = (up.antiDotI(look), right.antiDotI(look))
    val turning = flight.turning

    // less of it while the plane turns there already
    val pitch = Math.clamp(5 * offUp * (if (turning.antiDotI(levelRight) * offUp > 0) 0.7 else 1), -1.0, 1.0)
    if (flight.isOnWheels) return Stick(pitch, roll = Math.clamp(2 * right.y, -1.0, 1.0), yaw = Math.clamp(3 * offRight + turning.y, -1.0, 1.0), throttle)

    val roll = 5 * offRight * (if (turning.antiDotI(look) * offRight > 0) 0.1 else 1)
    val levelling = 0.01 * up.antiDotI(levelRight) / (offRight * offRight + offUp * offUp + 0.01)
    Stick(pitch, roll = Math.clamp(roll - levelling, -1.0, 1.0), yaw = 0, throttle)
  }
}
