package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.physics.{Pga3dForque, Pga3dInertiaLocal, Pga3dPhysicsBody, Pga3dVelocity}
import me.kright.gametools.pga3d.{Pga3dBivector, Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.gametools.physics1d.{OdeSolverCache, OdeSolverRK4}
import me.kright.prostor.model.Placement

/** An I-16 in the air: a body with the forces of its engine, of the air and of its weight.
 *
 * @param speed m/s, ahead */
final class Flight(start: Placement, speed: Double) {
  private[examples] val body = new Pga3dPhysicsBody(Flight.inertia, start.pose, Pga3dVelocity.linear(Pga3dVector(0, 0, speed)).toBivector)
  private val engine = new Engine(power = 551_625, leastSpeed = 20)
  private val cache = new OdeSolverCache

  private var asked = Stick.rest
  private var borne = 1.0

  /** the last one of [[step]] */
  def stick: Stick = asked

  /** What the wings bore at the last [[step]], in weights of the plane: 1 in level flight, below 0 under a pushed stick. */
  def load: Double = borne

  def pose: Pga3dMotor = body.motor

  def position: Pga3dPoint = body.globalCenter

  /** m/s */
  def velocity: Pga3dVector = body.transform.sandwich(Pga3dVector(body.localB.wx, body.localB.wy, body.localB.wz))

  /** rad/s about an axis in the world, clockwise to who looks along it */
  def turning: Pga3dVector = body.transform.sandwich(Pga3dVector(body.localB.yz, -body.localB.xz, body.localB.xy))

  def step(stick: Stick, dt: Double): Unit = {
    asked = stick
    val ofAir = Airframe.forque(body.localB, stick, Atmosphere.density(position.y))
    borne = Pga3dForque.getLinearForce(ofAir).y / (Flight.gravity * Flight.inertia.mass)
    OdeSolverRK4.step(body, dt, _ => body.addGlobalForque(forque(stick)), cache)
  }

  /** all forces and their moments, in the world */
  def forque(stick: Stick): Pga3dBivector = {
    val velocity = body.localB
    val thrust = Pga3dForque.force(Pga3dPoint.center, Pga3dVector(0, 0, engine.thrust(stick.throttle, speed = velocity.wz)))
    val turning = Flight.inertia(Pga3dBivector(0, 0, 0, velocity.xy, velocity.xz, velocity.yz))
    val ofPlane = thrust + Airframe.forque(velocity, stick, Atmosphere.density(position.y)) - turning * Flight.friction
    body.transform.sandwich(ofPlane) + Pga3dForque.force(position, Pga3dVector(0, -Flight.gravity * Flight.inertia.mass, 0))
  }
}


object Flight {
  val gravity = 9.8

  /** kg and kg·m²: about the wings, the vertical and the nose */
  private val inertia = Pga3dInertiaLocal(mass = 1400, mryz = 3080, mrxz = 5520, mrxy = 2440)
  /** the share of its turning that a plane loses in a second */
  private val friction = 0.1
}
