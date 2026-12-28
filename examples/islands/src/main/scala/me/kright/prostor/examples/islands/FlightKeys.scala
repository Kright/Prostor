package me.kright.prostor.examples.islands

import me.kright.prostor.examples.sounds.KeyGroup

import scala.collection.immutable.ArraySeq

/** The keys of the flight, for the list on the screen. */
object FlightKeys {
  /** these act at any time */
  val first: ArraySeq[(String, String)] = ArraySeq("F1" -> "show or hide this list", "Tab" -> "menu of the demo", "M" -> "screen: field of view, monitors", "Esc" -> "free the mouse")
  val firstWithSound: ArraySeq[(String, String)] = first.map((key, what) => if (key == "Tab") ("Tab, Start" -> "menu of the demo, headphones") else (key, what))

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

  private val stick = ArraySeq("W  S" -> "nose down, up", "A  D" -> "roll", "Q  E" -> "rudder", "Shift  Ctrl" -> "throttle", "B" -> "brakes of the wheels")
  private val anew = "R" -> "begin anew"
  private val byMouse = KeyGroup("Flight", ("mouse" -> "where the plane flies") +: stick :+ ("L" -> "lamps of the plane") :+ ("T" -> "its trail of smoke") :+ ("2" -> "fly by the keys alone") :+ anew)
  private val byKeys = KeyGroup("Flight", stick :+ ("L" -> "lamps of the plane") :+ ("T" -> "its trail of smoke") :+ ("1" -> "fly after the mouse") :+ anew)
  private val camera = KeyGroup("Camera", ArraySeq("right button" -> "look around", "wheel" -> "nearer, farther", "Z" -> "zoom", "C" -> "free camera"))
  private val freeCamera = KeyGroup("Free camera", ArraySeq("mouse" -> "turn", "W A S D" -> "fly", "Q  E" -> "down, up", "Shift" -> "ten times faster", "gamepad" -> "both sticks, L1 R1 down, up, R2 faster", "wheel" -> "speed", "C" -> "back to the plane"))
  private val world = KeyGroup("World", ArraySeq("[  ]" -> "earlier, later in the day", "P" -> "pause", "−  =" -> "slower, faster"))
  private val panels = ArraySeq("F2" -> "the frame, pass by pass", "F3" -> "times, memory, settings")
  private val engineOfOne = KeyGroup("Engine", panels :+ ("F11  F12" -> "full screen, a picture"))
  private val engineOfThree = KeyGroup("Engine", panels :+ ("F11" -> "full screen, three monitors") :+ ("F12" -> "a picture"))
}
