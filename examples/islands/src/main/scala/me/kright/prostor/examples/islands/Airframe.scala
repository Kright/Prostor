package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.physics.Pga3dForque
import me.kright.gametools.pga3d.{Pga3dBivector, Pga3dPoint, Pga3dVector}

/** The wing, the fin and the rudders of an I-16 in the air, by two angles of the flow; a wing lifts most at 0.3 rad and less beyond. */
object Airframe {
  private val wingArea = 14.5
  private val finArea = 2.0
  private val bodyArea = 0.5
  private val stallAngle = 0.3
  /** the nose goes up by itself, as if the stick were drawn by this */
  private val trim = 0.3

  /** The force of the air and its moment, in the axes of the plane.
   *
   * @param velocity of the plane, in its axes */
  def forque(velocity: Pga3dBivector, stick: Stick, density: Double): Pga3dBivector = {
    val flow = Pga3dVector(velocity.wx, velocity.wy, velocity.wz)
    val speed = flow.norm
    val attack = -Math.asin(flow.y / (0.1 + speed))
    val slip = -Math.asin(flow.x / (0.1 + speed))

    val pressure = density * speed * speed / 2
    val lift = Pga3dVector(slip * pressure * finArea, liftShare(attack) * pressure * wingArea, 0)
    val drag = flow * -(speed * (density / 2 * bodyArea + 0.1 * Math.abs(attack) * wingArea + 0.1 * Math.abs(slip) * finArea))
    val force = lift + drag

    val rudders = density * flow.z * flow.z
    val noseUp = rudders * (2 * (stick.pitch + trim) - 6.1 * attack)
    val noseRight = rudders * (stick.yaw + 6.1 * slip)
    val rightWingDown = rudders * 5 * stick.roll - force.y * slip
    // that of a bivector lies as the turning it slows
    val damping = Pga3dForque.torque(Pga3dVector(velocity.yz, -velocity.xz, velocity.xy)) * (-5000 * density)

    Pga3dForque.force(Pga3dPoint.center, force) + Pga3dForque.torque(Pga3dVector(-noseUp, -noseRight, rightWingDown)) + damping
  }

  /** of the greatest lift */
  private def liftShare(attack: Double): Double =
    if (Math.abs(attack) <= stallAngle) attack / stallAngle else Math.signum(attack) * (Math.PI - Math.abs(attack)) / (Math.PI - stallAngle)
}
