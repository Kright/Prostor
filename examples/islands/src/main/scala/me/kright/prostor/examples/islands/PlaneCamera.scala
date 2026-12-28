package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.engine.camera.ChaseCamera
import me.kright.prostor.examples.sounds.Gamepad
import org.lwjgl.glfw.GLFW.*

/** Behind the plane, where the mouse has turned it and as far as the wheel has moved it, or free of it: then the keys fly it, by the time of who looks and not of the world. */
final class PlaneCamera(app: ProstorApp, ground: Archipelago, pad: Gamepad) {
  private val chase = new ChaseCamera(PlaneCamera.nearest, PlaneCamera.usual, farthest = 100)
  private val camera = chase.flying
  camera.speed = 40
  private val sticks = new CameraSticks(pad)
  private var isAway = false
  /** how high it stands behind the plane, a share of the distance: more, and the ground before the nose is seen */
  var lift: Double = PlaneCamera.usualLift
  /** the look to come back to */
  private var keptYaw, keptPitch = 0.0

  def isFree: Boolean = isAway

  /** whether the mouse turns it without a button */
  def hasMouse: Boolean = camera.hasMouse

  def look: Pga3dVector = camera.forward

  def look_=(way: Pga3dVector): Unit = camera.lookAt(camera.position + way)

  /** the angle of the picture, of the middle one of three, until the player has set another */
  def fovY: Double = if (app.monitors.areThree) PlaneCamera.fovOfThree else PlaneCamera.fovOfOne

  def zoom: Double = if (app.input.isDown(GLFW_KEY_Z)) 2.3 else 1

  /** away from where it is now, or back behind the plane with the look it had there */
  def switch(): Unit = {
    isAway = !isAway
    if (isAway) {
      keptYaw = camera.yaw
      keptPitch = camera.pitch
    } else {
      camera.yaw = keptYaw
      camera.pitch = keptPitch
    }
  }

  /** free of the plane, there */
  def leaveTo(place: Pga3dPoint, seen: Pga3dPoint): Unit = {
    if (!isAway) switch()
    camera.position = place
    camera.lookAt(seen)
  }

  /** by the cross of a gamepad, 1 later and -1 earlier, while it is free */
  def hours: Double = if (isAway) sticks.hours else 0

  /** @param distance metres from the plane, to be changed by the wheel again */
  def standAt(distance: Double): Unit = chase.standAt(distance)

  /** once a frame, before `look` is asked for */
  def turn(): Unit =
    if (isAway) {
      camera.fly(app.input, app.dt)
      sticks.move(camera, app.dt)
    } else chase.turn(app.input, app.dt)

  /** @param plane where it is seen */
  def pose(plane: Pga3dPoint): Pga3dMotor = {
    if (!isAway) {
      val behind = chase.behind(plane, lift, times = if (app.monitors.areThree) PlaneCamera.backForThree else 1)
      camera.position = Pga3dPoint(behind.x, Math.max(behind.y, ground.surface(behind.x, behind.z) + 1.5), behind.z)
    }
    camera.pose
  }
}


object PlaneCamera {
  private inline val fovOfOne = 0.95
  /** the sides have the rest: a wide angle in the middle would draw them out */
  private inline val fovOfThree = 0.6
  /** the plane is as large in the middle monitor as in a single one, and as high */
  private val backForThree = Math.tan(fovOfOne / 2) / Math.tan(fovOfThree / 2)
  /** the tail is 4.5 m behind the middle, a wing as long to its side */
  inline val nearest = 7.0
  inline val usual = 12.0
  inline val usualLift = 0.2
  /** to see the strip over the canopy */
  inline val liftOfLanding = 0.33
}
