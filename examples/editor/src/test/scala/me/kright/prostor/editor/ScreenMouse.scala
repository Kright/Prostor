package me.kright.prostor.editor

import java.awt.event.{InputEvent, KeyEvent}
import java.awt.{MouseInfo, Robot}

/** The mouse and the keys of the display by a process of its own, for a window is told of them only in its turns: `x,y` goes there and clicks, `click` clicks where it is, `to:x,y` drags from there, other words are typed.
 * After each of these the window has some turns, of which [[EditorWindow]] tells by a byte: a picture of llvmpipe on a busy machine may take longer than any time that is given here. */
object ScreenMouse {
  private inline val steps = 10

  def main(args: Array[String]): Unit = {
    val robot = new Robot
    robot.setAutoDelay(20)
    for (arg <- args) {
      if (arg.startsWith("to:")) {
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK)
        settle(robot, 300)
        go(robot, arg.stripPrefix("to:"))
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK)
      } else {
        if (arg.contains(',')) go(robot, arg)
        if (arg.contains(',') || arg == "click") click(robot) else arg.foreach(press(robot, _))
      }
      settle(robot, 300)
    }
  }

  private def go(robot: Robot, place: String): Unit = {
    val Array(x, y) = place.split(',').map(_.toInt): @unchecked
    val from = MouseInfo.getPointerInfo.nn.getLocation.nn
    for (i <- 1 to steps) robot.mouseMove(from.x + (x - from.x) * i / steps, from.y + (y - from.y) * i / steps)
    settle(robot, 300)
  }

  /** @param least ms */
  private def settle(robot: Robot, least: Int): Unit = {
    robot.delay(least)
    System.in.skipNBytes(System.in.available)
    // the first may be of a turn that had begun before
    System.in.readNBytes(3)
  }

  private def click(robot: Robot): Unit = {
    robot.mousePress(InputEvent.BUTTON1_DOWN_MASK)
    settle(robot, 60)
    robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK)
  }

  private def press(robot: Robot, letter: Char): Unit = {
    val key = KeyEvent.getExtendedKeyCodeForChar(letter)
    robot.keyPress(key)
    settle(robot, 60)
    robot.keyRelease(key)
    // the next may be for what this one opens
    settle(robot, 60)
  }
}
