package me.kright.prostor.editor

import me.kright.prostor.engine.FrameInput
import org.lwjgl.glfw.GLFW.*

/** A key and what is held with it, no more and no less.
 *
 * @param key by `GLFW_KEY_…` */
private[editor] final case class KeyChord(key: Int, isCtrl: Boolean = false, isShift: Boolean = false, isAlt: Boolean = false) derives CanEqual {
  def wasPressed(input: FrameInput): Boolean = input.wasPressed(key) &&
    isCtrl == input.isCtrlDown && isShift == input.isShiftDown && isAlt == input.isAltDown

  /** as Blender writes it: `Ctrl+Shift+Z` */
  override def toString: String = s"${if (isCtrl) "Ctrl+" else ""}${if (isShift) "Shift+" else ""}${if (isAlt) "Alt+" else ""}${KeyChord.nameOf(key)}"
}


private[editor] object KeyChord {
  def ctrl(key: Int): KeyChord = KeyChord(key, isCtrl = true)

  def shift(key: Int): KeyChord = KeyChord(key, isShift = true)

  def alt(key: Int): KeyChord = KeyChord(key, isAlt = true)

  private def nameOf(key: Int): String = key match {
    case GLFW_KEY_SPACE => "Space"
    case GLFW_KEY_ESCAPE => "Esc"
    case GLFW_KEY_ENTER => "Enter"
    case GLFW_KEY_TAB => "Tab"
    case GLFW_KEY_DELETE => "Delete"
    case GLFW_KEY_HOME => "Home"
    case GLFW_KEY_END => "End"
    case GLFW_KEY_KP_DECIMAL => "numpad ."
    case GLFW_KEY_KP_DIVIDE => "numpad /"
    case _ if key >= GLFW_KEY_KP_0 && key <= GLFW_KEY_KP_9 => s"numpad ${key - GLFW_KEY_KP_0}"
    case _ if key >= GLFW_KEY_F1 && key <= GLFW_KEY_F25 => s"F${key - GLFW_KEY_F1 + 1}"
    // the codes of GLFW are the letters of a US keyboard
    case _ if key > GLFW_KEY_SPACE && key <= GLFW_KEY_GRAVE_ACCENT => key.toChar.toString
    case _ => throw new IllegalArgumentException(s"the key $key has no name here")
  }
}
