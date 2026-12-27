package me.kright.prostor.examples.islands

import scala.collection.immutable.ArraySeq

/** Keys and what they do, under a heading. */
final case class KeyGroup(name: String, keys: ArraySeq[(String, String)])


object KeyGroup {
  /** those that act now, the ones a newcomer needs first
   *
   * @param hasThree monitors, which F11 goes to */
  def of(isFree: Boolean, isDemo: Boolean, steering: Steering, hasThree: Boolean): ArraySeq[KeyGroup] = {
    val engine = if (hasThree) engineOfThree else engineOfOne
    if (isFree) ArraySeq(freeCamera, world, engine)
    else if (isDemo) ArraySeq(camera, world, engine)
    else if (steering == Steering.ByMouse) ArraySeq(byMouse, camera, world, engine)
    else ArraySeq(byKeys, camera, world, engine)
  }

  private val stick = ArraySeq("W  S" -> "nose down, up", "A  D" -> "roll", "Q  E" -> "rudder", "Shift  Ctrl" -> "throttle")
  private val anew = "R" -> "begin anew"
  private val byMouse = KeyGroup("Flight", ("mouse" -> "where the plane flies") +: stick :+ ("L" -> "lamps of the plane") :+ ("T" -> "its trail of smoke") :+ ("2" -> "fly by the keys alone") :+ anew)
  private val byKeys = KeyGroup("Flight", stick :+ ("L" -> "lamps of the plane") :+ ("T" -> "its trail of smoke") :+ ("1" -> "fly after the mouse") :+ anew)
  private val camera = KeyGroup("Camera", ArraySeq("right button" -> "look around", "wheel" -> "nearer, farther", "Z" -> "zoom", "C" -> "free camera"))
  private val freeCamera = KeyGroup("Free camera", ArraySeq("mouse" -> "turn", "W A S D" -> "fly", "Q  E" -> "down, up", "Shift" -> "ten times faster", "wheel" -> "speed", "C" -> "back to the plane"))
  private val world = KeyGroup("World", ArraySeq("[  ]" -> "earlier, later in the day", "P" -> "pause", "−  =" -> "slower, faster"))
  private val panels = ArraySeq("F2" -> "the frame, pass by pass", "F3" -> "times, memory, settings")
  private val engineOfOne = KeyGroup("Engine", panels :+ ("F11  F12" -> "full screen, a picture"))
  private val engineOfThree = KeyGroup("Engine", panels :+ ("F11" -> "full screen, three monitors") :+ ("F12" -> "a picture"))
}
