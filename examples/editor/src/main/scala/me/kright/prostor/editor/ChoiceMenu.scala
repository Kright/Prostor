package me.kright.prostor.editor

import imgui.ImGui
import imgui.flag.{ImGuiCond, ImGuiWindowFlags}
import me.kright.prostor.engine.ProstorApp
import org.lwjgl.glfw.GLFW.*

import scala.collection.immutable.ArraySeq

/** A list to choose from, under the mouse: what is typed leaves those that have it in their names, the arrows go through them, Enter or a click takes one, Esc or the right button none.
 * While it is open all keys are its own. */
private[editor] final class ChoiceMenu(app: ProstorApp) {
  private var title = ""
  private var offer: String => ArraySeq[MenuChoice] = _ => ArraySeq.empty
  private var typed = ""
  private var at = 0
  private var isShown = false
  /** where the mouse was */
  private var x, y = 0.0

  def isOpen: Boolean = isShown

  /** those that are left by what is typed */
  def offered: ArraySeq[MenuChoice] = offer(typed)

  def open(title: String, choices: ArraySeq[MenuChoice]): Unit = open(title, ChoiceMenu.having(choices, _))

  /** @param offer of what is typed: a name that nothing has yet */
  def open(title: String, offer: (typed: String) => ArraySeq[MenuChoice]): Unit = {
    this.title = title
    this.offer = offer
    typed = ""
    at = 0
    isShown = true
    x = app.input.x
    y = app.input.y
  }

  /** Once a frame, before what may open it: the key that does would be typed into it. */
  def follow(): Unit = if (isShown) {
    val input = app.input
    if (input.wasPressed(GLFW_KEY_ESCAPE) || input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_RIGHT)) isShown = false
    else {
      if (input.typed.nonEmpty) leaveThose(typed + input.typed)
      if (input.wasPressed(GLFW_KEY_BACKSPACE)) leaveThose(typed.dropRight(1))
      val left = offered
      if (input.wasPressed(GLFW_KEY_DOWN)) at = Math.min(at + 1, left.size - 1)
      if (input.wasPressed(GLFW_KEY_UP)) at = Math.max(at - 1, 0)
      if ((input.wasPressed(GLFW_KEY_ENTER) || input.wasPressed(GLFW_KEY_KP_ENTER)) && left.nonEmpty) take(left(at))
    }
  }

  /** between `nextFrame` and `draw` */
  def draw(): Unit = if (isShown) {
    val letter = ImGui.getFontSize.toFloat
    val free = ImGui.getMainViewport
    val (screenWide, screenHigh, top) = (free.getWorkSizeX, free.getWorkSizeY, free.getWorkPosY)
    val (wide, high) = (Math.min(ChoiceMenu.width * letter, screenWide), Math.min(ChoiceMenu.height * letter, screenHigh))
    ImGui.setNextWindowPos(Math.clamp((x * app.windowShare).toFloat - letter, 0f, screenWide - wide), Math.clamp((y * app.windowShare).toFloat - letter, top, top + screenHigh - high), ImGuiCond.Always)
    ImGui.setNextWindowSizeConstraints(wide, 0f, wide, high)
    if (ImGui.begin("editor/menu", ChoiceMenu.flags)) {
      ImGui.textDisabled(title)
      ImGui.sameLine()
      ImGui.textUnformatted(s"$typed|")
      ImGui.separator()
      val left = offered
      if (left.isEmpty) ImGui.textDisabled("nothing of that name")
      for ((choice, i) <- left.zipWithIndex) {
        if (choice.heading.nonEmpty && (i == 0 || left(i - 1).heading != choice.heading)) ImGui.separatorText(choice.heading)
        if (ImGui.selectable(s"${choice.name}##$i", i == at)) take(choice)
        if (i == at) ImGui.setScrollHereY()
        val hint = if (choice.isNow) "now" else choice.hint
        if (hint.nonEmpty) {
          ImGui.sameLine(wide - ImGui.calcTextSizeX(hint) - letter)
          ImGui.textDisabled(hint)
        }
      }
    }
    ImGui.end()
  }

  private def leaveThose(text: String): Unit = {
    typed = text
    at = 0
  }

  /** closed first: it may open another */
  private def take(choice: MenuChoice): Unit = {
    isShown = false
    choice.run()
  }
}


private[editor] object ChoiceMenu {
  /** in heights of a letter */
  private inline val width = 30f
  private inline val height = 24f
  /** those with all words of what is typed in their names */
  def having(choices: ArraySeq[MenuChoice], typed: String): ArraySeq[MenuChoice] = {
    val words = typed.toLowerCase.split(' ').filter(_.nonEmpty)
    choices.filter(choice => words.forall(s"${choice.name} ${choice.otherNames}".toLowerCase.contains(_)))
  }

  private val flags = ImGuiWindowFlags.NoTitleBar | ImGuiWindowFlags.NoResize | ImGuiWindowFlags.NoMove | ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.AlwaysAutoResize
}
