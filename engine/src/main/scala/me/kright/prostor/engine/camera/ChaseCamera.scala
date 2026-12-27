package me.kright.prostor.engine.camera

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.FrameInput

/** The look of who follows something: the mouse turns it round that and the wheel brings it nearer.
 *
 * @param nearest metres */
final class ChaseCamera(nearest: Double, usual: Double, farthest: Double) {
  /** turned by the mouse while it is held, see [[MouseHold]]; where it stands is said by the program */
  val flying = new FlyingCamera(Pga3dPoint(0, 0, 0), holdsMouse = true)
  flying.radiansPerPixel = 0.005
  private var distance, askedDistance = usual

  /** @param distance to be changed by the wheel again */
  def standAt(distance: Double): Unit = {
    this.distance = distance
    askedDistance = distance
  }

  /** once a frame */
  def turn(input: FrameInput, dt: Double): Unit = {
    flying.turn(input)
    askedDistance = Math.clamp(askedDistance * Math.pow(ChaseCamera.shareOfStep, input.wheel), nearest, farthest)
    distance += (askedDistance - distance) * (1 - Math.exp(-10 * dt))
  }

  /** where it sees `target` before it
   *
   * @param lift  over the line of the look, a share of the distance: the target is so much under the middle of the picture
   * @param times as far as the wheel says */
  def behind(target: Pga3dPoint, lift: Double, times: Double = 1): Pga3dPoint = {
    val up = Pga3dVector.crossRightHanded(flying.right, flying.forward)
    target - flying.forward * (distance * times) + up * (distance * lift)
  }
}


private object ChaseCamera {
  private inline val shareOfStep = 0.85
}
