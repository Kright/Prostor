package me.kright.prostor.editor

import imgui.ImGui
import imgui.flag.{ImGuiCol, ImGuiHoveredFlags}
import me.kright.prostor.engine.ProstorApp
import org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** The [[KeyTable]] as menus along the top. A line that is clicked is run by [[answer]] after a frame without the menu, where its key would be:
 * by then the button is up, and a picture that is saved has no menu in it. */
private[editor] final class EditorBar(app: ProstorApp, keys: KeyTable, door: AgentDoor, doorWindow: DoorWindow) {
  private val menus = keys.parts.groupBy(_.menu)
  /** of the lists of a menu that is open, by their commands: a list may be of all files of a folder */
  private val offered = mutable.HashMap[String, ArraySeq[MenuChoice]]()
  private var isShown = false
  private var lineUnder = ""
  private var taken: (() => Unit) | Null = null

  /** Keys and clicks belong to it. */
  def isOpen: Boolean = isShown

  /** a line was clicked and is not run yet */
  def isAboutToRun: Boolean = taken != null

  /** the name of the line that the mouse is over, empty for none */
  def under: String = lineUnder

  /** Once a turn, where keys are answered.
   *
   * @return whether a line was clicked, so that the mouse is far from what is begun by it */
  def answer(): Boolean = {
    val run = taken
    taken = null
    if (run != null) run()
    run != null
  }

  /** Between `nextFrame` and `draw`, before all other panels: they lie under it.
   *
   * @param isFree no motion and no other menu goes on */
  def draw(isFree: Boolean): Unit = {
    val isGivenUp = isShown && app.input.wasPressed(GLFW_KEY_ESCAPE)
    isShown = false
    lineUnder = ""
    // darker than usual: grey keys and white numbers are read over it
    ImGui.pushStyleColor(ImGuiCol.HeaderHovered, 0.16f, 0.29f, 0.46f, 1f)
    ImGui.pushStyleColor(ImGuiCol.SliderGrab, 0.22f, 0.4f, 0.64f, 1f)
    if (ImGui.beginMainMenuBar()) {
      for (menu <- EditorMenu.values; parts <- menus.get(menu)) submenu(menu.toString, isFree) {
        isShown = true
        if (isGivenUp) ImGui.closeCurrentPopup()
        drawMenu(parts)
      }
      drawDoor()
      ImGui.endMainMenuBar()
    }
    ImGui.popStyleColor(2)
    if (!isShown) offered.clear()
  }

  private def drawMenu(parts: ArraySeq[MenuPart]): Unit = {
    val seen = parts.filter(part => part.draw != null || commandsOf(part).nonEmpty)
    val isOneList = seen.flatMap(commandsOf).size == 1
    for ((part, i) <- seen.zipWithIndex) {
      if (i > 0 && (part.name.isEmpty || seen(i - 1).name.isEmpty)) ImGui.separator()
      if (part.name.isEmpty) drawPart(part, isOneList) else submenu(part.name)(drawPart(part, isOneList))
    }
  }

  private def drawPart(part: MenuPart, isOneList: Boolean): Unit = {
    val fields = part.draw
    if (fields != null) fields()
    for (command <- commandsOf(part)) {
      if (command.choices == null) drawLine(command)
      else if (isOneList) {
        drawLine(command)
        drawChoices(command)
      } else drawList(command)
    }
  }

  private def drawLine(command: EditorCommand): Unit = {
    val (why, isOn, detail) = (command.refusal(), command.isOn, command.detail())
    val name = if (detail == null) command.name else s"${command.name}: ${EditorBar.cut(detail)}"
    if (ImGui.menuItem(s"$name###${command.name}", command.keys, isOn != null && isOn(), why == null)) taken = () => keys.run(command)
    if (isUnder(command.name) && why != null) ImGui.setTooltip(why)
  }

  /** ImGui has no place for a key on a line that opens a menu */
  private def drawList(command: EditorCommand): Unit = {
    val (list, x, y, wide, letter) = (ImGui.getWindowDrawList, ImGui.getCursorScreenPosX, ImGui.getCursorScreenPosY, ImGui.getContentRegionAvailX, ImGui.getFontSize.toFloat)
    val color = ImGui.getColorU32(ImGuiCol.TextDisabled)
    val place = x + wide - 1.3f * letter - ImGui.calcTextSizeX(command.keys)
    val why = command.refusal()
    submenu(command.name, isFree = why == null, room = command.keys.length + 4)(drawChoices(command))
    if (lineUnder == command.name && why != null) ImGui.setTooltip(why)
    list.addText(place, y, color, command.keys)
  }

  private def drawChoices(command: EditorCommand): Unit = {
    val choices = offered.getOrElseUpdate(command.name, command.choices.nn())
    val headings = choices.map(_.heading).distinct
    for (heading <- headings) {
      val under = choices.filter(_.heading == heading)
      if (heading.isEmpty) drawChoices(under)
      else if (under.size > EditorBar.mostAtOnce) submenu(heading)(drawChoices(under))
      else {
        ImGui.separatorText(heading)
        drawChoices(under)
      }
    }
  }

  private def drawChoices(choices: ArraySeq[MenuChoice]): Unit = for ((choice, i) <- choices.zipWithIndex) {
    if (ImGui.menuItem(s"${choice.name}##$i", choice.hint, choice.isNow)) taken = choice.run
    isUnder(choice.name)
  }

  private def drawDoor(): Unit = if (door.isOpen) {
    ImGui.setCursorPosX(ImGui.getWindowWidth - ImGui.calcTextSizeX(EditorBar.doorSign) - 2 * ImGui.getFontSize)
    ImGui.pushStyleColor(ImGuiCol.Text, 0.55f, 0.85f, 0.6f, 1f)
    if (ImGui.menuItem(EditorBar.doorSign)) doorWindow.show()
    ImGui.popStyleColor()
    isUnder(EditorBar.doorSign)
  }

  /** @param room letters to the right of the name */
  private def submenu(name: String, isFree: Boolean = true, room: Int = 0)(body: => Unit): Unit = {
    val isOpened = ImGui.beginMenu(s"$name${" " * room}###$name", isFree)
    isUnder(name)
    if (isOpened) {
      body
      ImGui.endMenu()
    }
  }

  /** of the last item of ImGui */
  private def isUnder(name: String): Boolean = {
    val isHovered = ImGui.isItemHovered(ImGuiHoveredFlags.AllowWhenDisabled)
    if (isHovered) lineUnder = name
    isHovered
  }

  private def commandsOf(part: MenuPart): ArraySeq[EditorCommand] = part.rows.collect { case command: EditorCommand => command }
}


private object EditorBar {
  /** of one heading; more get a menu of their own */
  private inline val mostAtOnce = 12
  private inline val doorSign = "● remote"
  /** letters of what stands behind a name */
  private inline val mostLetters = 36

  private def cut(text: String): String = if (text.length <= mostLetters) text else s"${text.take(mostLetters - 1)}…"
}
