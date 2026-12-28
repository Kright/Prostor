package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.physics.{Pga3dForque, Pga3dFriction, Pga3dPhysicsBody, Pga3dVelocity}
import me.kright.gametools.pga3d.{Pga3dBivector, Pga3dVector}
import me.kright.gametools.physics1d.SpringElasticity

import scala.collection.immutable.ArraySeq

/** All by which the plane meets the ground: three wheels, and the ends of its body, which scrape at a light touch and break at a hard one. Water breaks it too. */
final class Undercarriage(ground: Archipelago) {
  val left: Wheel = Undercarriage.mainWheel(side = 1)
  val right: Wheel = Undercarriage.mainWheel(side = -1)
  val tail: Wheel = new Wheel(PlaneShape.tailHub, PlaneShape.tailWheelRadius, travel = 0.2, SpringElasticity(softK = 38_000, softZoneTravel = 0.1, stiffK = 90_000), damping = 3500, steers = true)
  val wheels: ArraySeq[Wheel] = ArraySeq(left, right, tail)

  private var broken = false
  private var isScraping = false
  /** seconds in the air, m/s of falling at the end of them */
  private var inAir = 0.0
  private var falling = 0.0
  private var landed: Landing | Null = null

  /** by a touch that was too hard, or by water: it flies no more */
  def isBroken: Boolean = broken

  /** on one of the two wheels at least */
  def isOnWheels: Boolean = left.isOnGround || right.isOnGround

  def scrapes: Boolean = isScraping

  /** the last one; null if it has not come down yet */
  def landing: Landing | Null = landed

  /** all forces of the ground and their moments, in the world */
  def forque(body: Pga3dPhysicsBody, stick: Stick): Pga3dBivector = {
    var sum = Pga3dBivector()
    for (wheel <- wheels) {
      val contact = wheel.contact(body, stick, ground)
      if (contact != null) sum += contact.forque
    }
    for (end <- PlaneShape.ends) {
      val place = body.transform.sandwich(end)
      val depth = ground.hills.height(place.x, place.z) - place.y
      if (depth > 0) {
        val normal = ground.hills.normal(place.x, place.z)
        val velocity = Pga3dVelocity.pointLinearVelocity(place, body.transform.sandwich(body.localB))
        val away = velocity.antiDotI(normal)
        val load = Math.max(0, Undercarriage.stiffness * depth - Undercarriage.damping * away)
        val friction = Pga3dFriction.const(minVelocity = 0.3, force = Undercarriage.friction * load)
        sum += Pga3dForque.force(place, normal * load + friction(velocity - normal * away))
      }
    }
    sum
  }

  /** once a step of the body, at its end */
  def advance(body: Pga3dPhysicsBody, stick: Stick, dt: Double): Unit = {
    for (wheel <- wheels) wheel.advance(body, stick, ground)
    isScraping = false
    for (end <- PlaneShape.ends) {
      val place = body.transform.sandwich(end)
      if (place.y < ground.surface(place.x, place.z)) {
        val velocity = Pga3dVelocity.pointLinearVelocity(place, body.transform.sandwich(body.localB))
        isScraping = true
        broken ||= velocity.antiDotI(ground.hills.normal(place.x, place.z)) < -Undercarriage.hardest
      }
    }
    for (wheel <- wheels) {
      val lowest = body.transform.sandwich(wheel.hub).y - wheel.radius + wheel.pressed
      broken ||= lowest < 0 || wheel.pressed >= wheel.travel
    }

    if (landed != null) landed.nn.secondsAgo += dt
    if (isOnWheels) {
      if (inAir > Undercarriage.leastFlight) landed = new Landing(falling)
      inAir = 0
    } else {
      inAir += dt
      falling = -body.transform.sandwich(Pga3dVector(body.localB.wx, body.localB.wy, body.localB.wz)).y
    }
  }
}


object Undercarriage {
  /** N/m, N·s/m and a share of the load, of an end of the body on the ground */
  private val stiffness = 150_000.0
  private val damping = 8000.0
  private val friction = 0.5
  /** m/s with which an end of the body may touch */
  private val hardest = 3.0
  /** seconds in the air after which it is another landing and no hop */
  private val leastFlight = 1.5

  private def mainWheel(side: Int): Wheel =
    new Wheel(PlaneShape.hub(side), PlaneShape.wheelRadius, travel = 0.3, SpringElasticity(softK = 60_000, softZoneTravel = 0.15, stiffK = 160_000), damping = 7000, steers = false)
}
