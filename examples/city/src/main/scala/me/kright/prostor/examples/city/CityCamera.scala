package me.kright.prostor.examples.city

import me.kright.gametools.mathutil.MathUtil
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.FrameInput
import me.kright.prostor.model.Placement
import me.kright.prostor.nature.Land
import me.kright.prostor.region.{RegionGroundKind, RegionPoint}
import me.kright.prostor.view.Viewpoint
import org.lwjgl.glfw.GLFW.*

/** Over a city as over a map that has heights: the left button drags the ground, the right one turns the view round the place in its middle, the wheel goes to what is under the mouse, keys and sticks fly.
 * G walks. While nobody touches anything a [[CityTour]] flies by itself. */
final class CityCamera(start: CityEye) {
  var eye: CityEye = start
  /** with the ground of who walks; null for the bare land, and nothing in the way */
  var pavements: PavementFinder | Null = null
  /** what is flown while nobody touches anything; null for nothing */
  var tour: CityTour | Null = null
  var secondsToTour = 45.0
  /** by a menu: as G does, at the next [[follow]] or as soon as a [[pavements pavement]] is found there */
  var askedToWalk = false
  private var isWalk = false
  private var idleSeconds = 0.0
  private var moved = Pga3dVector.zero
  /** what the left button holds */
  private var held: Pga3dPoint | Null = null
  /** what the right button turns the view round */
  private var pivot: Pga3dPoint | Null = null
  /** what is left of the wheel, as a power of e of the distance */
  private var zoom = 0.0
  private var zoomTo: Pga3dPoint | Null = null
  private var glide: CityGlide | Null = null
  /** the key that began a glide is still held in the next frames: that does not end it */
  private var isLetGo = false

  /** m/s of the last [[follow]] */
  def velocity: Pga3dVector = moved

  def isWalking: Boolean = isWalk

  def isOnTour: Boolean = tour != null && !isWalk && idleSeconds >= secondsToTour

  /** Begins the tour at once: at the start, or by a menu. */
  def beginTour(): Unit = {
    isWalk = false
    glide = null
    idleSeconds = Double.PositiveInfinity
  }

  /** at once, as after a jump */
  def jump(to: CityEye): Unit = {
    eye = to
    glide = null
    zoom = 0
    isWalk = false
    idleSeconds = 0
    moved = Pga3dVector.zero
  }

  def glideTo(to: CityEye): Unit = {
    isWalk = false
    idleSeconds = 0
    begin(new CityGlide(eye, to))
  }

  /** Once a frame.
   *
   * @param before the viewpoint of the last frame, by which the mouse points; null at first
   * @param width  of the picture, in the pixels of the mouse */
  def follow(input: FrameInput, land: Land, before: Viewpoint | Null, width: Int, height: Int, dt: Double): Unit = {
    val from = eye.place
    val isTouched = CityCamera.isTouched(input)
    idleSeconds = if (isTouched) 0 else idleSeconds + dt
    if (!isTouched) isLetGo = true
    else if (isLetGo && !isWalk) glide = null
    if (input.wasPressed(GLFW_KEY_G) || input.pad.wasPressed(GLFW_GAMEPAD_BUTTON_Y)) askedToWalk = true
    if (askedToWalk) askedToWalk = !(if (isWalk) goUp() else goDown(land))

    val (gliding, flown) = (glide, tour)
    if (gliding != null) {
      eye = gliding.next(dt)
      if (gliding.isOver) glide = null
    }
    else if (flown != null && isOnTour) eye = flown.next(eye, land, dt)
    else {
      if (flown != null) flown.leave()
      if (before != null) {
        val camera = before.groups(0).cameras(0)
        val way = camera.towards((input.x + before.margin) / (width + 2 * before.margin), (input.y + before.margin) / (height + 2 * before.margin)).normalizedByNorm
        if (isWalk) turnByMouse(input) else {
          drag(input, land, way)
          turnRound(input, land)
          zoomBy(input, land, way, dt)
        }
      }
      fly(input, land, dt)
    }
    if (dt > 0) moved = (eye.place - from) * (1 / dt)
  }

  private def begin(glide: CityGlide): Unit = {
    this.glide = glide
    isLetGo = false
  }

  /** whether it is done, as [[goDown]] */
  private def goUp(): Boolean = {
    isWalk = false
    val level = Placement.turn(eye.yaw).axisZ
    begin(new CityGlide(eye, eye.copy(place = eye.place + level * -150 + Pga3dVector(0, 130, 0), pitch = -0.6)))
    true
  }

  private def goDown(land: Land): Boolean = {
    val place = eye.place
    val far = land.hit(place, eye.forward, within = 3000)
    val to = if (far.isInfinite) place else place + eye.forward * far
    val standing = if (pavements == null) eye.copy(place = to.copy(y = land.surface(to.x, to.z)) + CityCamera.upright, pitch = 0) else pavements.nn.standing(to.x, to.z, eye.yaw)
    if (standing == null) return false
    begin(new CityGlide(eye, standing))
    isWalk = true
    true
  }

  private def drag(input: FrameInput, land: Land, way: Pga3dVector): Unit = {
    val place = eye.place
    if (input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_LEFT)) {
      val far = land.hit(place, way, within = CityCamera.farthestHold)
      held = if (far.isInfinite) null else place + way * far
    }
    if (!input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_LEFT)) held = null
    val holds = held
    // near the horizon a pixel is a kilometre
    if (holds != null && way.y < -0.03) {
      val now = place + way * ((holds.y - place.y) / way.y)
      eye = eye.copy(place = lifted(Pga3dPoint(place.x + holds.x - now.x, place.y, place.z + holds.z - now.z), land))
    }
  }

  private def turnRound(input: FrameInput, land: Land): Unit = {
    val buttons = input.mouseButtons
    val isTurning = buttons.isDown(GLFW_MOUSE_BUTTON_RIGHT) || buttons.isDown(GLFW_MOUSE_BUTTON_MIDDLE)
    if (buttons.wasPressed(GLFW_MOUSE_BUTTON_RIGHT) || buttons.wasPressed(GLFW_MOUSE_BUTTON_MIDDLE)) {
      val far = land.hit(eye.place, eye.forward, within = CityCamera.farthestPivot)
      pivot = if (far.isInfinite) null else eye.place + eye.forward * far
    }
    if (!isTurning) pivot = null
    input.capturesMouse = isTurning
    if (isTurning) turn(input.dx, input.dy)(land)
  }

  private def turnByMouse(input: FrameInput): Unit = {
    val isTurning = input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_LEFT) || input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_RIGHT)
    input.capturesMouse = isTurning
    if (isTurning) eye = eye.copy(yaw = eye.yaw + input.dx * CityCamera.radiansPerPixel, pitch = CityCamera.limited(eye.pitch - input.dy * CityCamera.radiansPerPixel))
  }

  private def turn(dx: Double, dy: Double)(land: Land): Unit = {
    val turned = eye.copy(yaw = eye.yaw + dx * CityCamera.radiansPerPixel, pitch = CityCamera.limited(eye.pitch - dy * CityCamera.radiansPerPixel))
    val round = pivot
    eye = if (round == null) turned else turned.copy(place = lifted(round - turned.forward * (eye.place - round).norm, land))
  }

  private def zoomBy(input: FrameInput, land: Land, way: Pga3dVector, dt: Double): Unit = {
    if (input.wheel != 0) {
      val far = land.hit(eye.place, way, within = CityCamera.farthestHold)
      zoomTo = eye.place + way * (if (far.isInfinite) 1000 else far)
      zoom = Math.clamp(zoom + input.wheel * CityCamera.zoomOfStep, -2.0, 2.0)
    }
    val to = zoomTo
    if (to != null && zoom != 0) {
      val part = if (Math.abs(zoom) < 1e-3) zoom else zoom * (1 - Math.exp(-dt / 0.09))
      zoom -= part
      val away = eye.place - to
      val far = Math.max(away.norm * Math.exp(-part), if (part > 0) 3 else 0)
      eye = eye.copy(place = lifted(to + away * (Math.min(far, CityCamera.farthest) / away.norm), land))
    }
  }

  private def fly(input: FrameInput, land: Land, dt: Double): Unit = {
    val pad = input.pad
    val ahead = input.axis(GLFW_KEY_W, GLFW_KEY_S) + (if (input.areKeysTaken) 0 else input.axis(GLFW_KEY_UP, GLFW_KEY_DOWN)) - pad.axis(GLFW_GAMEPAD_AXIS_LEFT_Y)
    val aside = input.axis(GLFW_KEY_D, GLFW_KEY_A) + input.axis(GLFW_KEY_RIGHT, GLFW_KEY_LEFT) + pad.axis(GLFW_GAMEPAD_AXIS_LEFT_X)
    val up = input.axis(GLFW_KEY_E, GLFW_KEY_Q) + pad.trigger(GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER) - pad.trigger(GLFW_GAMEPAD_AXIS_LEFT_TRIGGER)
    val (turnX, turnY) = (pad.axis(GLFW_GAMEPAD_AXIS_RIGHT_X), pad.axis(GLFW_GAMEPAD_AXIS_RIGHT_Y))
    if (turnX != 0 || turnY != 0) eye = eye.copy(yaw = eye.yaw + turnX * 1.6 * dt, pitch = CityCamera.limited(eye.pitch - turnY * 1.2 * dt))

    val place = eye.place
    val over = place.y - land.surface(place.x, place.z)
    val isFast = input.isShiftDown || pad.isDown(GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER)
    val wanted = if (isWalk) {
      val forward = Placement.turn(eye.yaw).axisZ
      (forward * ahead + eye.right * aside) * (if (isFast) 7 else 2.2)
    } else {
      (eye.forward * ahead + eye.right * aside + Pga3dVector(0, up, 0)) * (Math.clamp(0.7 * over, 6.0, 500.0) * (if (isFast) 4 else 1))
    }
    // comes to its speed and rests by itself
    flown = flown + (wanted - flown) * (1 - Math.exp(-dt / (if (isWalk) 0.08 else 0.22)))
    if (flown.norm < 1e-3) flown = Pga3dVector.zero
    val to = place + flown * dt
    eye = eye.copy(place = if (isWalk) onFeet(place, to, land, dt) else lifted(to, land))
  }

  private var flown = Pga3dVector.zero

  private val under = new RegionPoint

  private def onFeet(from: Pga3dPoint, to: Pga3dPoint, land: Land, dt: Double): Pga3dPoint = {
    val finder = pavements
    if (finder == null) return to.copy(y = land.surface(to.x, to.z) + CityCamera.manHeight)
    val ground = finder.ground
    ground.isKnown(from.x, from.z, radius = CityCamera.readsTo)
    if (!ground.isKnown(from.x, from.z, radius = 1)) return from
    val feet = from - CityCamera.upright
    // a step up a stair is not yet under the feet, which come up softly
    def look(at: Pga3dPoint): Unit = ground.floorAt(at.x, at.y + 0.3, at.z, under)
    def isDry(at: Pga3dPoint): Boolean = {
      look(at)
      // at the foot of a quay the water may be shallow
      under.water < CityCamera.deepest && (under.kind != RegionGroundKind.Water || under.height > at.y - 1)
    }
    val goes = ground.push((to - CityCamera.upright).copy(y = feet.y), CityCamera.halfOfMan)
    // along a bank; who is in water already may go where he likes
    val now = if (isDry(goes) || !isDry(feet)) goes else if (isDry(goes.copy(z = feet.z))) goes.copy(z = feet.z) else if (isDry(goes.copy(x = feet.x))) goes.copy(x = feet.x) else feet
    look(now)
    now.copy(y = MathUtil.interpolate(feet.y, under.height, 1 - Math.exp(-dt / 0.12))) + CityCamera.upright
  }

  private def lifted(place: Pga3dPoint, land: Land): Pga3dPoint =
    place.copy(y = Math.clamp(place.y, land.surface(place.x, place.z) + CityCamera.lowest, CityCamera.farthest))
}


object CityCamera {
  val manHeight: Double = 1.7
  val upright: Pga3dVector = Pga3dVector(0, manHeight, 0)
  /** metres, with what a man keeps from a wall */
  val halfOfMan: Double = 0.45
  /** metres of water that one still walks through */
  val deepest: Double = 0.4
  /** metres around who walks where the ground is read before he comes */
  private inline val readsTo = 80.0
  private inline val lowest = 1.5
  private inline val farthest = 40_000.0
  private inline val farthestHold = 60_000.0
  private inline val farthestPivot = 20_000.0
  private inline val radiansPerPixel = 0.0028
  private inline val zoomOfStep = 0.22

  private def limited(pitch: Double): Double = Math.clamp(pitch, -1.55, 1.2)

  private def isTouched(input: FrameInput): Boolean = {
    val pad = input.pad
    def isPadTouched: Boolean = pad.isConnected && ((0 to GLFW_GAMEPAD_BUTTON_LAST).exists(pad.isDown) || (0 to GLFW_GAMEPAD_AXIS_RIGHT_Y).exists(axis => pad.axis(axis) != 0) ||
      pad.trigger(GLFW_GAMEPAD_AXIS_LEFT_TRIGGER) > 0 || pad.trigger(GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER) > 0)

    input.wheel != 0 || (0 until input.mouseButtons.count).exists(input.mouseButtons.isDown) || (0 until input.keys.count).exists(input.keys.isDown) || isPadTouched
  }
}
