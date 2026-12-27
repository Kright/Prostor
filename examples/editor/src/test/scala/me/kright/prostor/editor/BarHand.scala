package me.kright.prostor.editor

import imgui.ImGui
import org.lwjgl.glfw.GLFW.{GLFW_KEY_ESCAPE, GLFW_MOUSE_BUTTON_LEFT}

/** The mouse over the bar of an [[EditorHand]]: it looks for a line by its name as a person does, going along the heads and down the menu, and clicks it. What it does ImGui has and the scene
 * has not, as with a window. */
final class BarHand(hand: EditorHand) {
  private def bar: EditorBar = hand.editor.bar

  /** by the names of a head, of lines that open more, and of the last line */
  def click(path: String*): Unit = {
    goTo(path*)
    press()
  }

  /** the names from the top of a menu, or of one within it, to its end */
  def linesOf(path: String*): Vector[String] = {
    if (path.size == 1) {
      goTo(path*)
      press()
    } else {
      goTo(path*)
      hand.turn(20)
      find("", isThere = name => name.nonEmpty && name != path.last)(Iterator.range(hand.x.toInt, hand.app.width, 12).map(x => (x.toDouble, hand.y)))
    }
    val x = hand.x + 10
    val seen = Iterator.range(if (path.size == 1) 26 else hand.y.toInt, hand.app.height, 11).map { y =>
      move(x, y)
      bar.under
    }.filter(_.nonEmpty).toVector.distinct
    hand.press(GLFW_KEY_ESCAPE)
    hand.turn(2)
    seen
  }

  /** the last line is under the mouse and not clicked */
  def goTo(path: String*): Unit = {
    val y = 8.0
    find(path.head)(Iterator.range(5, hand.app.width - 5, 8).map(x => (x.toDouble, y)))
    if (path.size > 1 && !bar.isOpen) press()
    for ((line, i) <- path.zipWithIndex.drop(1)) {
      val before = path(i - 1)
      if (i > 1) {
        hand.turn(20)
        find("", isThere = name => name.nonEmpty && name != before)(Iterator.range(hand.x.toInt, hand.app.width, 12).map(x => (x.toDouble, hand.y)))
        hand.turn(2)
      }
      val x = hand.x + 10
      find(line)(Iterator.range(if (i == 1) 26 else Math.max(26, hand.y.toInt - 300), hand.app.height, 9).map(y => (x, y.toDouble)))
    }
  }

  /** and what the line does is begun */
  def press(): Unit = {
    button(isDown = true)
    button(isDown = false)
    hand.turn(3)
  }

  /** held at the place of now, moved and let go */
  def drag(right: Double)(meanwhile: => Unit): Unit = {
    button(isDown = true)
    hand.turn()
    move(hand.x + right, hand.y)
    meanwhile
    button(isDown = false)
    hand.turn(2)
  }

  def move(x: Double, y: Double): Unit = {
    hand.x = x
    hand.y = y
    hand.turnWith(ImGui.getIO.addMousePosEvent(x.toFloat, y.toFloat))
    hand.turn()
  }

  private def button(isDown: Boolean): Unit = hand.turnWith(ImGui.getIO.addMouseButtonEvent(GLFW_MOUSE_BUTTON_LEFT, isDown))

  private def find(name: String, isThere: String => Boolean)(places: Iterator[(Double, Double)]): Unit = {
    var seen = Vector.empty[String]
    while (!isThere(bar.under)) {
      if (!places.hasNext) throw new IllegalStateException(s"no line \"$name\" among ${seen.distinct.mkString(", ")}")
      val (x, y) = places.next()
      move(x, y)
      seen :+= bar.under
    }
  }

  private def find(name: String)(places: Iterator[(Double, Double)]): Unit = find(name, isThere = _ == name)(places)
}
