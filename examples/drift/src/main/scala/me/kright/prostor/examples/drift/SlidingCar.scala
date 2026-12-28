package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.SteppedPose
import me.kright.prostor.examples.street.CarWheel
import me.kright.prostor.examples.town.Obstacle
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.Scene

import scala.collection.immutable.ArraySeq

/** The physics of the example, a bicycle whose tyres hold the road only so much. The throttle spins the rear wheels, the brake stops the car and then takes it back.
 * Until somebody drives it goes round by itself.
 *
 * @param obstacles push it out, and take of its speed what goes into them
 * @param ground    metres of it under a wheel, by x and z: the car stands on it, and is not slowed by it */
final class SlidingCar(obstacles: ArraySeq[Obstacle] = ArraySeq.empty, start: Placement = Placement.id, ground: (Double, Double) => Double = (_, _) => 0) {
  private var x = start.pose.origin.x
  private var z = start.pose.origin.z
  /** radians to the right of +z, and in a second */
  private var yaw = start.angles.yaw
  private var turning = 0.0
  private val stand = new WheelStand(ground)
  /** m/s along the axes of the world */
  private var speedX, speedZ = 0.0
  private var steer = 0.0
  private var rolled, rolledInStep = 0.0
  /** m/s, of the rubber of the rear wheels */
  private var rearSpeed = 0.0
  /** 0 to 1 */
  private var gas = 0.0
  private val lean = new BodyLean
  private var bite = 1.0
  /** m/s, by which the wheels turn faster after a clutch that was let go with the engine howling */
  private var flung = 0.0
  private var isByHand = false
  private var brakes = false
  private val body = new SteppedPose(place)

  /** How the rubber of an axle goes over the road, m/s; zero while it rolls. The front one is 0, the rear one 1. */
  private val slides = Array(Pga3dVector.zero, Pga3dVector.zero)

  def velocity: Pga3dVector = Pga3dVector(speedX, 0, speedZ)

  def slideOf(wheel: CarWheel): Pga3dVector = slides(if (wheel.isFront) 0 else 1)

  /** what a wheel bears, 1 when the car stands: by how the body leans, for the ear alone */
  def loadOf(wheel: CarWheel): Double = {
    val aside = lean.clockwise * (if (wheel.x > 0) -1 else 1)
    val ahead = lean.forwards * (if (wheel.isFront) 1 else -1)
    Math.max(0.1, 1 + SlidingCar.leanedLoad * (aside + ahead))
  }

  /** @param asked       null while nobody asks for anything
   * @param engineSpeed m/s, [[Gearbox.speed]]: what the rear wheels come to when the clutch is let go */
  def step(asked: DriverControls | Null, dt: Double, engineSpeed: Double = 0): Unit = {
    isByHand ||= asked != null
    val controls = if (asked != null) asked else if (isByHand) DriverControls.none else SlidingCar.byItself
    val (throttle, brake) = (controls.throttle, controls.brake)
    val ahead = speedZ * Math.cos(yaw) - speedX * Math.sin(yaw)
    steer += Math.clamp(steerTo(controls.right, ahead) - steer, -SlidingCar.steering * dt, SlidingCar.steering * dt)

    brakes = brake > 0 && (ahead > 0.5 || controls.isClutched)
    // how much slower wheels with brakes turn; with the engine off them the brakes hold the car where it stands
    val held = {
      val usual = 1 - SlidingCar.brakedSlip * brake
      if (controls.isClutched) Math.max(0, Math.min(usual, 1 - SlidingCar.heldSlip * brake / Math.abs(ahead))) else usual
    }
    val pulled = {
      if (controls.isLocked) 0.0
      else if (brakes) held * ahead
      else if (controls.isClutched) ahead * 0.99
      else if (brake > 0) Math.max(ahead - 2 * brake, -6 * brake)
      else if (throttle > 0) Math.max(ahead, 0) + 9 * throttle * Math.clamp(1.4 - ahead / 30, 0.0, 1.0)
      else ahead * 0.99
    }
    val rear = if (controls.isLocked || brake > 0 || throttle == 0 || controls.isClutched) {
      flung = 0
      pulled
    } else {
      if (bite == 0) flung = Math.clamp(engineSpeed - pulled, 0.0, SlidingCar.mostFlung)
      flung *= Math.exp(-dt / SlidingCar.flungSeconds)
      if (bite == 1) pulled + flung else ahead + (pulled + flung - ahead) * bite
    }
    bite = if (controls.isClutched) 0 else Math.min(1, bite + dt / SlidingCar.biting)
    val (beforeX, beforeZ) = (speedX, speedZ)
    push(0, along = SlidingCar.half, turned = yaw + steer, surface = if (brakes) held else 1, isShare = true, dt)
    push(1, along = -SlidingCar.half, turned = yaw, surface = rear, isShare = false, dt)

    val (pushX, pushZ) = ((speedX - beforeX) / dt, (speedZ - beforeZ) / dt)
    lean.step(ahead = pushZ * Math.cos(yaw) - pushX * Math.sin(yaw), left = pushX * Math.cos(yaw) + pushZ * Math.sin(yaw), dt)

    yaw += turning * dt
    x += speedX * dt
    z += speedZ * dt
    for (obstacle <- obstacles; ball <- SlidingCar.balls) hit(obstacle, ball)
    stand.step(x, z, yaw, dt)
    rearSpeed = rear
    gas = if ((brake > 0 || controls.isLocked) && !controls.isClutched) 0 else throttle
    rolledInStep = rear / Roadster.wheelRadius * dt
    rolled += rolledInStep
    body.step(place)
  }

  /** @param share between the last two steps */
  def pose(share: Double): Pga3dMotor = body.at(share)

  /** what the driver sees by */
  def seat(share: Double): Pga3dMotor = Roadster.seat(pose(share), lean)

  /** radians to the right, of the front wheels */
  def steered: Double = steer

  def isBraking: Boolean = brakes

  /** m/s, of the rubber of the rear wheels, ahead */
  def driven: Double = rearSpeed

  /** 0 to 1, what the driver asks of the engine */
  def throttle: Double = gas

  def isGoingBack: Boolean = rearSpeed < -0.1

  def isStanding: Boolean = velocity.norm < 0.1

  /** how much of the engine the clutch lets through to the wheels: 0 while it is pressed, 1 a quarter of a second after it */
  def clutch: Double = bite

  /** whether somebody has driven it: before that it goes round by itself */
  def isDriven: Boolean = isByHand

  /** @param turns of the engine in a minute, for the dial */
  def show(scene: Scene, model: LoadedModel, share: Double, turns: Double): Unit = {
    Roadster.show(scene, model, pose(share), steer, rolled - (1 - share) * rolledInStep, velocity.norm, turns, lean)
  }

  /** At speed the front wheels turn by what bends the way best, against a slide of the rear by its angle more, and at a walk to the lock.
   *
   * @param right -1 to 1, 0 lets the wheel go
   * @param ahead m/s */
  private def steerTo(right: Double, ahead: Double): Double = {
    if (!isByHand) return 0.45
    if (ahead <= 1) return right * SlidingCar.lock

    // of the rear axle
    val toRight = -speedX * Math.cos(yaw) - speedZ * Math.sin(yaw) - SlidingCar.half * turning
    val slide = Math.atan2(toRight, ahead)
    val (side, share) = (Math.signum(right), Math.abs(right))
    side * Math.min(SlidingCar.bend(share, ahead) + share * Math.max(side * slide, 0), SlidingCar.lock)
  }

  /** The road holds an axle against its slide, by no more than its grip, and turns the car by it.
   *
   * @param along   where the axle is, m before the middle of the car
   * @param surface how fast the wheel rolls, m/s; with `isShare` a part of what the road goes by it */
  private def push(axle: Int, along: Double, turned: Double, surface: Double, isShare: Boolean, dt: Double): Unit = {
    val throughX = speedX - along * Math.cos(yaw) * turning
    val throughZ = speedZ - along * Math.sin(yaw) * turning
    val (aheadX, aheadZ) = (-Math.sin(turned), Math.cos(turned))
    val rolls = if (isShare) surface * (throughX * aheadX + throughZ * aheadZ) else surface
    val slide = Pga3dVector(throughX - rolls * aheadX, 0, throughZ - rolls * aheadZ)
    slides(axle) = slide
    val held = -SlidingCar.grip / 2 / Math.sqrt(slide.normSquare + 1.5 * 1.5)
    kick(-along * Math.sin(yaw), along * Math.cos(yaw), slide.x * held * dt, slide.z * held * dt)
  }

  /** The car leaves the obstacle, its speed into it is lost, and some of that along it.
   *
   * @param along where the middle of a ball of the body is, m before the middle of the car */
  private def hit(obstacle: Obstacle, along: Double): Unit = {
    val (ballX, ballZ) = (-along * Math.sin(yaw), along * Math.cos(yaw))
    val out = obstacle.wayOut(Pga3dPoint(x + ballX, 0.5, z + ballZ), SlidingCar.halfWidth)
    val depth = out.norm
    if (depth == 0) return

    x += out.x
    z += out.z
    val (outX, outZ) = (out.x / depth, out.z / depth)
    // from the middle of the car to where they touch
    val (armX, armZ) = (ballX - outX * SlidingCar.halfWidth, ballZ - outZ * SlidingCar.halfWidth)
    val (throughX, throughZ) = (speedX - armZ * turning, speedZ + armX * turning)
    val into = -(throughX * outX + throughZ * outZ)
    if (into > 0) {
      val lever = armX * outZ - armZ * outX
      val push = into * (1 + SlidingCar.bounce) / (1 + lever * lever / SlidingCar.inertia)
      val (alongX, alongZ) = (throughX + into * outX, throughZ + into * outZ)
      val rub = Math.min(SlidingCar.rubbing * push / Math.max(Math.hypot(alongX, alongZ), 1e-9), 0.5)
      kick(armX, armZ, push * outX - rub * alongX, push * outZ - rub * alongZ)
    }
  }

  /** changes the speed by m/s, as a push does at a place so far from the middle of the car */
  private def kick(armX: Double, armZ: Double, byX: Double, byZ: Double): Unit = {
    speedX += byX
    speedZ += byZ
    turning += (armX * byZ - armZ * byX) / SlidingCar.inertia
  }

  private def place: Pga3dMotor = Placement.at(x, stand.height, z, yaw, pitch = stand.pitch, bank = stand.bank).pose
}


private object SlidingCar {
  private val half = Roadster.wheelBase / 2
  /** radians: more than a usual car has, as those made to drift */
  val lock = 0.95
  /** radians in a second */
  private val steering = 2.5
  /** m/s² */
  private val grip = 9.0
  /** m², of a kilogram of the car */
  private val inertia = 1.6
  /** the body is three balls to what it hits, m before the middle of the car */
  private val halfWidth = 0.87
  private val balls = ArraySeq(Roadster.box.max.z - halfWidth, 0.0, Roadster.box.min.z + halfWidth)
  /** of the speed into an obstacle, what is left backwards */
  private val bounce = 0.2
  /** seconds, of a clutch that is let go */
  private val biting = 0.25
  private val flungSeconds = 0.5
  /** m/s: more than that the road takes from the engine before the wheels have it */
  private val mostFlung = 6.0
  /** of the push of an obstacle, what holds the car as it slides along */
  private val rubbing = 0.4
  /** of a wheel's load for a radian of the body: a turn at the limit, 0.05 rad, takes half of it from the inner wheels */
  private val leanedLoad = 10.0
  /** of the speed, by how much braked wheels turn slower */
  private val brakedSlip = 0.2
  /** m/s, the least of it with the clutch pressed */
  private val heldSlip = 0.7
  /** radians of the front wheels that bend the way best */
  private val mostBend = 0.55
  private val byItself = DriverControls(throttle = 0.75, brake = 0, right = 0, isLocked = false)

  /** Radians of the front wheels: a part of the steering wheel bends the way by that part of what the tyres hold, which at speed is a small angle, and only near its end the front slides.
   *
   * @param share 0 to 1, of the steering wheel */
  private def bend(share: Double, ahead: Double): Double = {
    val held = Math.min(Math.atan(Roadster.wheelBase * grip / (ahead * ahead)) / mostBend, 1)
    mostBend * share * (held + (1 - held) * Math.pow(share, 8))
  }
}
