package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.FrameInput
import me.kright.prostor.engine.camera.ChaseCamera
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.GLFW_KEY_C

/** The camera of `drift`. The mouse turns it round the car, or the head of who sits there, and the wheel brings it nearer; when the mouse has been still for a while, it comes back
 * behind the car. C goes on to the next [[DriftView]], which begins straight. */
final class CarCamera(start: DriftView = DriftView.behind) {
  private val chase = new ChaseCamera(nearest = 3.2, usual = 5.4, farthest = 40)
  private val look = chase.flying
  look.pitch = CarCamera.downwards
  private var shown = start
  /** radians, where it looks when nobody turns it */
  private var heading = 0.0
  private var stillFor = CarCamera.patience
  private val aside = Placement.at(16, 1.7, -14).pose.origin

  def view: DriftView = shown

  /** whether the mouse turns it without a button */
  def hasMouse: Boolean = look.hasMouse

  /** once a frame */
  def turn(input: FrameInput, car: Pga3dMotor, dt: Double): Unit = {
    if (input.wasPressed(GLFW_KEY_C)) {
      shown = shown.next
      stillFor = CarCamera.patience
      look.yaw = heading
      look.pitch = rest
    }

    // it turns after the car, half a second later, and a head at once
    val turned = Math.IEEEremainder(Placement.anglesOf(car.axisZ).yaw - heading, 2 * Math.PI) * (if (shown == DriftView.seat) 1 else 1 - Math.exp(-2 * dt))
    heading += turned
    look.yaw += turned
    chase.turn(input, dt)

    val isMoved = input.capturesMouse && (input.dx != 0 || input.dy != 0)
    stillFor = if (isMoved) 0 else stillFor + dt
    if (stillFor >= CarCamera.patience) {
      val share = 1 - Math.exp(-4 * dt)
      look.yaw += Math.IEEEremainder(heading - look.yaw, 2 * Math.PI) * share
      look.pitch += (rest - look.pitch) * share
    }
  }

  /** @param seat what the driver sees by */
  def pose(car: Pga3dMotor, seat: Pga3dMotor): Pga3dMotor = {
    shown match {
      case DriftView.behind =>
        val place = chase.behind(car.origin + Pga3dVector(0, 0.75, 0), lift = 0.08)
        look.position = Pga3dPoint(place.x, Math.max(place.y, 0.3), place.z)
        look.pose
      case DriftView.seat =>
        seat.geometric(Placement.turn(look.yaw - heading, look.pitch))
      case DriftView.aside => Placement.looking(aside, car.origin + Pga3dVector(0, 0.8, 0)).pose
    }
  }

  private def rest: Double = if (shown == DriftView.seat) CarCamera.overTheHood else CarCamera.downwards
}


object CarCamera {
  /** seconds without a move of the mouse, after which it comes back */
  val patience = 3.0
  private inline val downwards = -0.12
  private inline val overTheHood = -0.1
}
