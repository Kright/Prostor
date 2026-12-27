package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.{FrameInput, SteppedPose}
import me.kright.prostor.examples.street.CarWheel
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.Scene
import org.lwjgl.glfw.GLFW.*

import scala.collection.immutable.ArraySeq

/** The physics of the example, a bicycle whose tyres hold the road only so much. W spins the rear wheels, S brakes and then goes back, A and D steer, the space bar locks the
 * rear wheels. Until a key is pressed it goes round by itself.
 *
 * @param obstacles push it out, and take of its speed what goes into them */
final class SlidingCar(obstacles: ArraySeq[Obstacle] = ArraySeq.empty) {
  private var x, z = 0.0
  /** radians to the right of +z, and in a second */
  private var yaw, turning = 0.0
  /** m/s along the axes of the world */
  private var speedX, speedZ = 0.0
  private var steer = 0.0
  private var rolled, rolledInStep = 0.0
  /** m/s, of the rubber of the rear wheels */
  private var rearSpeed = 0.0
  /** in a minute, of the engine */
  private var engineTurns = SlidingCar.idling
  private val lean = new BodyLean
  private var isByHand = false
  private var brakes = false
  private val body = new SteppedPose(place)

  /** How the rubber of an axle goes over the road, m/s; zero while it rolls. The front one is 0, the rear one 1. */
  private val slides = Array(Pga3dVector.zero, Pga3dVector.zero)

  def velocity: Pga3dVector = Pga3dVector(speedX, 0, speedZ)

  def slideOf(wheel: CarWheel): Pga3dVector = slides(if (wheel.isFront) 0 else 1)

  def step(input: FrameInput, dt: Double): Unit = {
    def isDown(key: Int): Boolean = input.isDown(key)

    isByHand ||= SlidingCar.keys.exists(isDown)
    val throttle = if (!isByHand) 0.75 else if (isDown(GLFW_KEY_W)) 1.0 else 0.0
    val brake = if (isDown(GLFW_KEY_S)) 1.0 else 0.0
    val ahead = speedZ * Math.cos(yaw) - speedX * Math.sin(yaw)
    val right = (if (isDown(GLFW_KEY_D)) 1 else 0) - (if (isDown(GLFW_KEY_A)) 1 else 0)
    steer += Math.clamp(steerTo(right, ahead) - steer, -SlidingCar.steering * dt, SlidingCar.steering * dt)

    brakes = brake > 0 && ahead > 0.5
    val rear = {
      if (isDown(GLFW_KEY_SPACE)) 0.0
      else if (brakes) 0.8 * ahead
      else if (brake > 0) Math.max(ahead - 2, -6.0)
      else if (throttle > 0) Math.max(ahead, 0) + 9 * throttle * Math.clamp(1.4 - ahead / 30, 0.0, 1.0)
      else ahead * 0.99
    }
    val (beforeX, beforeZ) = (speedX, speedZ)
    push(0, along = SlidingCar.half, turned = yaw + steer, surface = if (brakes) 0.8 else 1, isShare = true, dt)
    push(1, along = -SlidingCar.half, turned = yaw, surface = rear, isShare = false, dt)

    val (pushX, pushZ) = ((speedX - beforeX) / dt, (speedZ - beforeZ) / dt)
    lean.step(ahead = pushZ * Math.cos(yaw) - pushX * Math.sin(yaw), left = pushX * Math.cos(yaw) + pushZ * Math.sin(yaw), dt)

    yaw += turning * dt
    x += speedX * dt
    z += speedZ * dt
    for (obstacle <- obstacles; ball <- SlidingCar.balls) hit(obstacle, ball)
    rearSpeed = rear
    rolledInStep = rear / Roadster.wheelRadius * dt
    rolled += rolledInStep
    val turns = Math.max(SlidingCar.idling, Math.abs(rear) / Roadster.wheelRadius * 60 / (2 * Math.PI) * SlidingCar.secondGear)
    engineTurns += (turns - engineTurns) * (1 - Math.exp(-7 * dt))
    body.step(place)
  }

  /** @param share between the last two steps */
  def pose(share: Double): Pga3dMotor = body.at(share)

  /** what the driver sees by */
  def seat(share: Double): Pga3dMotor = Roadster.seat(pose(share), lean)

  /** radians to the right, of the front wheels */
  def steered: Double = steer

  def isBraking: Boolean = brakes

  def isGoingBack: Boolean = rearSpeed < -0.1

  /** whether a key has been pressed: before that it goes round by itself */
  def isDriven: Boolean = isByHand

  def show(scene: Scene, model: LoadedModel, share: Double): Unit = {
    Roadster.show(scene, model, pose(share), steer, rolled - (1 - share) * rolledInStep, velocity.norm, engineTurns, lean)
  }

  /** At speed the front wheels turn by what bends the way best, against a slide of the rear by its angle more, and at a walk to the lock.
   *
   * @param right 1 or -1 for the left, 0 lets the wheel go
   * @param ahead m/s */
  private def steerTo(right: Int, ahead: Double): Double = {
    if (!isByHand) return 0.45
    // of the rear axle
    val toRight = -speedX * Math.cos(yaw) - speedZ * Math.sin(yaw) - SlidingCar.half * turning
    val slide = if (ahead > 1) Math.atan2(toRight, ahead) else steer
    right * Math.min(0.55 + Math.max(right * slide, 0), SlidingCar.lock)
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

  private def place: Pga3dMotor = Placement.at(x, 0, z, yaw).pose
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
  /** of the push of an obstacle, what holds the car as it slides along */
  private val rubbing = 0.4
  /** turns of the engine in a minute */
  private val idling = 850.0
  /** turns of the engine to one of the wheels, with the last gear */
  private val secondGear = 8.6
  private val keys = Seq(GLFW_KEY_W, GLFW_KEY_A, GLFW_KEY_S, GLFW_KEY_D, GLFW_KEY_SPACE)
}
