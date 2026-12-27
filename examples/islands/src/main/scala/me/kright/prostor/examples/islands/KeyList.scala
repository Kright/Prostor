package me.kright.prostor.examples.islands

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.view.LineColor
import me.kright.prostor.text.TextAlign
import org.lwjgl.glfw.GLFW.GLFW_KEY_F1

import scala.collection.immutable.ArraySeq

/** The keys and what they do, at the left of the middle display, until F1 hides them: who has pressed it knows how they come back. */
final class KeyList(app: ProstorApp) {
  var isShown = true

  /** between `nextFrame` and `draw` */
  def draw(groups: collection.Seq[KeyGroup]): Unit = {
    if (app.input.wasPressed(GLFW_KEY_F1)) isShown = !isShown
    if (isShown) {
      var y = KeyList.top
      for ((key, what) <- KeyList.first) {
        line(y, key, what, KeyList.gold)
        y += KeyList.step
      }
      for (group <- groups) {
        y += 0.4 * KeyList.step
        app.text.line(group.name, KeyList.left, y, KeyList.size, KeyList.heading, TextAlign.Left, edge = LineColor.black)
        y += KeyList.step
        for ((key, what) <- group.keys) {
          line(y, key, what, LineColor.white)
          y += KeyList.step
        }
      }
    }
  }

  private def line(y: Double, key: String, what: String, color: LineColor): Unit = {
    app.text.line(key, KeyList.left, y, KeyList.size, color, TextAlign.Left, edge = LineColor.black)
    app.text.line(what, KeyList.left + KeyList.column, y, KeyList.size, color, TextAlign.Left, edge = LineColor.black)
  }
}


object KeyList {
  private inline val left = 0.02
  private inline val column = 0.075
  private inline val top = 0.085
  private inline val size = 0.021
  private inline val step = 0.0265
  /** these act at any time */
  val first: ArraySeq[(String, String)] = ArraySeq("F1" -> "show or hide this list", "Tab" -> "menu of the demo", "M" -> "screen: field of view, monitors", "Esc" -> "free the mouse")
  val gold = LineColor(1, 0.80, 0.42)
  private val heading = LineColor(0.60, 0.85, 1)
}
