package me.kright.prostor.examples.sounds

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.text.TextAlign
import me.kright.prostor.view.LineColor
import org.lwjgl.glfw.GLFW.{GLFW_KEY_F1, GLFW_KEY_F3}

import scala.collection.immutable.ArraySeq

/** The keys and what they do, at the left of the middle display, until F1 hides them: who has pressed it knows how they come back. The panels of the inspector go to F3. */
final class KeyList(app: ProstorApp) {
  var isShown = true
  if (app.inspecting != null) app.inspecting.panelsKey = GLFW_KEY_F3

  /** between `nextFrame` and `draw`
   *
   * @param first  act at any time
   * @param column where the words begin after the keys, a share of the width */
  def draw(first: ArraySeq[(String, String)], groups: collection.Seq[KeyGroup], column: Double = 0.075): Unit = {
    if (app.input.wasPressed(GLFW_KEY_F1)) isShown = !isShown
    if (isShown) {
      var y = KeyList.top

      def tell(keys: ArraySeq[(String, String)], color: LineColor): Unit = for ((key, what) <- keys) {
        app.text.line(key, KeyList.left, y, KeyList.size, color, TextAlign.Left, edge = LineColor.black)
        app.text.line(what, KeyList.left + column, y, KeyList.size, color, TextAlign.Left, edge = LineColor.black)
        y += KeyList.step
      }
      tell(first, KeyList.gold)
      for (group <- groups) {
        y += 0.4 * KeyList.step
        app.text.line(group.name, KeyList.left, y, KeyList.size, KeyList.heading, TextAlign.Left, edge = LineColor.black)
        y += KeyList.step
        tell(group.keys, LineColor.white)
      }
    }
  }
}


object KeyList {
  private inline val left = 0.02
  private inline val top = 0.085
  private inline val size = 0.021
  private inline val step = 0.0265
  val gold = LineColor(1, 0.80, 0.42)
  private val heading = LineColor(0.60, 0.85, 1)
}
