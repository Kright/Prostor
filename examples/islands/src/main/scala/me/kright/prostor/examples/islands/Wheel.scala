package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.physics.{Pga3dForque, Pga3dPhysicsBody, Pga3dVelocity}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.physics1d.SpringElasticity

/** A wheel on a leg that goes in. A ray down the leg tells how far the ground is: by it the spring is pressed. The tyre is a spring too, that lets go when it is bent too far.
 *
 * @param hub     where it hangs in the air, in the axes of the plane
 * @param travel  metres the leg goes in at the most
 * @param damping N·s/m, of the leg
 * @param steers  by the pedals; it stands behind, so against them */
final class Wheel(val hub: Pga3dPoint, val radius: Double, val travel: Double, spring: SpringElasticity, damping: Double, val steers: Boolean) {
  private var last: WheelContact | Null = null
  private var rolledAngle = 0.0

  /** metres the leg is in */
  def pressed: Double = if (last == null) 0 else last.nn.pressed

  /** newtons */
  def load: Double = if (last == null) 0 else last.nn.load

  def isOnGround: Boolean = last != null

  /** radians since the start */
  def turned: Double = rolledAngle

  /** what holds it where the body is now, null in the air; it changes nothing */
  def contact(body: Pga3dPhysicsBody, stick: Stick, ground: Archipelago): WheelContact | Null = {
    val up = body.transform.sandwich(Pga3dVector(0, 1, 0))
    val top = body.transform.sandwich(hub + Pga3dVector(0, travel, 0))
    val far = ground.distance(top, -up, reach = travel + radius)
    if (far >= travel + radius) return null

    val pressed = travel + radius - far
    val place = top - up * far
    val normal = ground.hills.normal(place.x, place.z)
    val velocity = Pga3dVelocity.pointLinearVelocity(place, body.transform.sandwich(body.localB))
    val load = Math.max(0, spring.force(-pressed) - damping * velocity.antiDotI(normal))

    val steered = if (steers) Wheel.steering(stick.yaw, velocity.norm) else 0
    val nose = body.transform.sandwich(Pga3dVector(Math.sin(steered), 0, Math.cos(steered)))
    val left = Pga3dVector.crossRightHanded(normal, nose).normalizedByNorm
    val ahead = Pga3dVector.crossRightHanded(left, normal)
    val way = if (last == null) Pga3dVector.zero else place - last.nn.place
    val rolled = way.antiDotI(ahead)

    val resistance = load * (Wheel.rolling + (if (steers) 0 else Wheel.brakes * stick.brake))
    val bentAlong = clampTo(resistance / Wheel.stiffness, (if (last == null) 0 else last.nn.bentAlong) + rolled)
    val alongForce = -clampTo(resistance, Wheel.stiffness * bentAlong + Wheel.damping * velocity.antiDotI(ahead))

    // a tyre that rolls is made straight again by the part of it that comes to the ground
    val grip = Math.sqrt(Math.max(0, Wheel.grip * load * Wheel.grip * load - alongForce * alongForce))
    val bentAside = clampTo(grip / Wheel.stiffness, ((if (last == null) 0 else last.nn.bentAside) + way.antiDotI(left)) * Math.exp(-Math.abs(rolled) / Wheel.straightening))
    val asideForce = -clampTo(grip, Wheel.stiffness * bentAside + Wheel.damping * velocity.antiDotI(left))

    // Wheels before the centre of mass turn a plane round as soon as its pilot sleeps, and keys are no feet: so they hold it beside that centre.
    val held = if (steers) place else place - ahead * (place - body.globalCenter).antiDotI(ahead)
    val forque = Pga3dForque.force(place, normal * load + ahead * alongForce) + Pga3dForque.force(held, left * asideForce)
    new WheelContact(place, pressed, load, rolled, bentAlong, bentAside, forque)
  }

  /** once a step of the body, at its end */
  def advance(body: Pga3dPhysicsBody, stick: Stick, ground: Archipelago): Unit = {
    last = contact(body, stick, ground)
    if (last != null) rolledAngle += last.nn.rolled / radius
  }

  private def clampTo(most: Double, value: Double): Double = Math.clamp(value, -most, most)
}


object Wheel {
  /** of the load */
  private val rolling = 0.03
  private val brakes = 0.4
  private val grip = 0.7
  /** N/m and N·s/m, of a tyre */
  private val stiffness = 80_000.0
  private val damping = 2500.0
  /** metres of rolling */
  private val straightening = 0.5

  /** Radians to the left, for the nose to go to the right. Feet are gentle at speed: a turn never presses more than 0.3 of the weight aside.
   *
   * @param speed m/s */
  def steering(yaw: Double, speed: Double): Double = 0.5 * yaw / (1 + speed * speed / 25)
}
