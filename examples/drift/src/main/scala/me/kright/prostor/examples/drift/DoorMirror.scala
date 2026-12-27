package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dVector}
import me.kright.prostor.engine.FrameInput
import me.kright.prostor.scene.{Scene, SceneNode}
import org.lwjgl.glfw.GLFW.*

/** The arrows turn what a mirror of the [[Roadster]] shows, as the switch at the door of a car does. */
final class DoorMirror(scene: Scene) {
  /** how the glass, which looks along -z, is turned to the right of the driver and up */
  private var aside, up = 0.0

  /** once a frame
   *
   * @param glass null while it is not loaded */
  def turn(glass: SceneNode | Null, input: FrameInput, dt: Double): Unit = {
    def pressed(plus: Int, minus: Int): Double = (if (input.isDown(plus)) 1.0 else 0.0) - (if (input.isDown(minus)) 1.0 else 0.0)

    val (moreAside, moreUp) = (pressed(GLFW_KEY_RIGHT, GLFW_KEY_LEFT), pressed(GLFW_KEY_UP, GLFW_KEY_DOWN))
    if (glass != null && (moreAside != 0 || moreUp != 0)) {
      aside = Math.clamp(aside + DoorMirror.speed * dt * moreAside, -DoorMirror.most, DoorMirror.most)
      up = Math.clamp(up + DoorMirror.speed * dt * moreUp, -DoorMirror.most, DoorMirror.most)
      scene.mirrors.turn(glass, Pga3dRotor.rotation(Pga3dVector(0, 0, -1), Pga3dVector(-aside, up, -1).normalizedByNorm))
    }
  }
}


private object DoorMirror {
  /** in a second */
  private inline val speed = 0.15
  private inline val most = 0.3
}
