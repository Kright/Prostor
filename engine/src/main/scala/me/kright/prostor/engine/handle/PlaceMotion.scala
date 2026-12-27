package me.kright.prostor.engine.handle

import me.kright.prostor.engine.FrameInput
import org.lwjgl.glfw.GLFW.{GLFW_KEY_G, GLFW_KEY_R, GLFW_KEY_S}

/** What a key begins, or [[PlaceHandles.begin]].
 *
 * @param key    of GLFW
 * @param handle the first of those it stands for */
enum PlaceMotion(val key: Int, private[engine] val handle: PlaceHandle) derives CanEqual {
  case Move extends PlaceMotion(GLFW_KEY_G, PlaceHandle.MoveX)
  case Turn extends PlaceMotion(GLFW_KEY_R, PlaceHandle.TurnX)
  case Scale extends PlaceMotion(GLFW_KEY_S, PlaceHandle.Scale)
}


object PlaceMotion {
  given CanEqual[PlaceMotion | Null, Null] = CanEqual.derived

  private val all = PlaceMotion.values

  /** the one whose key was pressed, null for none */
  private[engine] def pressed(input: FrameInput): PlaceMotion | Null = {
    var i = 0
    while (i < all.length) {
      if (input.wasPressed(all(i).key)) return all(i)
      i += 1
    }
    null
  }
}
