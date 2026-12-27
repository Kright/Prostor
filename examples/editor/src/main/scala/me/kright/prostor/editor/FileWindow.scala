package me.kright.prostor.editor

import imgui.ImGui
import imgui.`type`.{ImBoolean, ImString}
import imgui.flag.{ImGuiCond, ImGuiHoveredFlags, ImGuiInputTextFlags, ImGuiKey, ImGuiSelectableFlags, ImGuiWindowFlags}

import java.io.IOException
import java.nio.file.{Files, InvalidPathException, Path}
import scala.collection.immutable.ArraySeq

/** Where a file is chosen: the folders, the files that may be, and a line for a path or a part of a name. Like the [[ChoiceMenu]] it has all keys while it is open, but of ImGui, whose field takes them.
 *
 * @param menu asks before another file is written over */
private[editor] final class FileWindow(menu: ChoiceMenu, kinds: ModelKinds) {
  private var asked: FileQuestion | Null = null
  private var folder = Path.of("").toAbsolutePath.nn
  private var entries = ArraySeq.empty[FolderEntry]
  private val typed = new ImString(FileWindow.longest)
  /** ImGui keeps the text of a field that is under way: another text is another field */
  private var field = 0
  /** turns in which nothing of ImGui was in hand: then the field gets the keys again */
  private var idle = 0
  /** among those that are left; -1 for none */
  private var at = -1
  private var goesToLine = false
  private var problem = ""
  private var wasUnder = ""
  private var hasKeyDown = false

  def isOpen: Boolean = asked != null

  /** The key that has done something here is down still: for the window of the system it goes down once more, now that no field takes it, and it would answer the next question. */
  def holdsKey: Boolean = hasKeyDown

  /** the name of the line that the mouse is over, empty for none */
  def under: String = wasUnder

  /** what is wrong with the last answer, empty for nothing */
  def complaint: String = problem

  /** @param folder that is seen first
   *  @param take   does it, and tells why it could not be done: the window stays then; null if it was */
  def askToOpen(folder: Path)(take: Path => String | Null): Unit = 
    ask(new FileQuestion("Open", "Open", file => FileNames.isScene(file) || kinds.has(file), s"${FileNames.scene}, ${kinds.text}", isSaving = false, take), folder, "")

  /** a file that is there is written over only after a question
   *
   * @param name at first */
  def askToSave(folder: Path, name: String)(take: Path => String | Null): Unit = ask(new FileQuestion("Save as", "Save", FileNames.isScene, FileNames.scene, isSaving = true, take), folder, name)

  /** For a folder, that is there or whose name is new. Nothing is asked about what is in it.
   *
   * @param verb what is done to it, for the button
   * @param name of a new one, at first */
  def askForFolder(title: String, verb: String, folder: Path, name: String)(take: Path => String | Null): Unit =
    ask(new FileQuestion(title, verb, isWanted = null, kinds = "", isSaving = true, take), folder, name)

  /** Between `nextFrame` and `draw`.
   *
   * @param isFree no menu is over it, that has the keys then */
  def draw(isFree: Boolean): Unit = {
    hasKeyDown &&= FileWindow.keys.exists(ImGui.isKeyDown(_))
    wasUnder = ""
    val question = asked
    if (question != null) {
      val letter = ImGui.getFontSize.toFloat
      val screen = ImGui.getMainViewport
      val isShown = new ImBoolean(true)
      ImGui.setNextWindowPos(screen.getWorkCenterX, screen.getWorkCenterY, ImGuiCond.Appearing, 0.5f, 0.5f)
      ImGui.setNextWindowSize(Math.min(FileWindow.width * letter, screen.getWorkSizeX), Math.min(FileWindow.height * letter, screen.getWorkSizeY), ImGuiCond.Appearing)
      if (ImGui.begin(s"${question.title}###files", isShown, ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.NoCollapse)) {
        ImGui.beginDisabled(!isFree)
        drawWay(question)
        drawEntries(question)
        drawField(question, isFree)
        ImGui.endDisabled()
        if (isFree) answerKeys(question)
      }
      ImGui.end()
      if (!isShown.get) giveUp()
    }
  }

  private def ask(question: FileQuestion, folder: Path, name: String): Unit = {
    asked = question
    problem = ""
    write(name)
    // the folder of a scene may be gone: the nearest that is there
    goTo(question, FileWindow.upFrom(folder.toAbsolutePath.normalize).find(Files.isDirectory(_)).getOrElse(this.folder))
  }

  private def giveUp(): Unit = asked = null

  private def write(text: String): Unit = {
    typed.set(text)
    field += 1
    idle = 0
  }

  /** it stays where it is if that cannot be read */
  private def goTo(question: FileQuestion, next: Path): Unit =
    try {
      entries = FolderEntry.of(next, file => !question.isOfFolder && question.isWanted.nn(file))
      folder = next
      at = -1
      problem = ""
      if (!question.isSaving) write("")
    } catch { case e: IOException => problem = s"$next cannot be read: ${e.getMessage}" }

  /** each folder from the root to here, to go up by a click */
  private def drawWay(question: FileQuestion): Unit = {
    for ((path, i) <- FileWindow.upFrom(folder).reverse.zipWithIndex) {
      val name = if (path.getFileName == null) path.toString else FileNames.nameOf(path)
      val wide = ImGui.calcTextSizeX(name) + 2 * ImGui.getStyle.getFramePaddingX
      if (i > 0) {
        ImGui.sameLine(0, 2)
        if (ImGui.getContentRegionAvailX < wide) ImGui.newLine()
      }
      if (ImGui.button(s"$name##$i")) goTo(question, path)
      see(name)
    }
  }

  private def drawEntries(question: FileQuestion): Unit = {
    val left = this.left
    var clicked: (() => Unit) | Null = null
    if (ImGui.beginChild("entries", 0f, -(2 * ImGui.getFrameHeightWithSpacing + ImGui.getTextLineHeightWithSpacing), true)) {
      if (left.isEmpty) ImGui.textDisabled(if (entries.isEmpty) question.whyEmpty else "nothing of that name; Enter takes it as a path")
      for ((entry, i) <- left.zipWithIndex) {
        if (ImGui.selectable(s"${entry.name}${if (entry.isFolder) "/" else ""}##$i", i == at, ImGuiSelectableFlags.AllowDoubleClick)) {
          clicked = if (ImGui.isMouseDoubleClicked(0)) () => enter(question, entry) else () => choose(question, i)
        }
        see(entry.name)
        if (i == at && goesToLine) {
          goesToLine = false
          ImGui.setScrollHereY()
        }
        if (entry.time.nonEmpty) {
          ImGui.sameLine(ImGui.getWindowWidth - ImGui.calcTextSizeX(entry.time) - 2 * ImGui.getFontSize)
          ImGui.textDisabled(entry.time)
        }
      }
    }
    ImGui.endChild()
    if (clicked != null) clicked.nn()
  }

  private def drawField(question: FileQuestion, isFree: Boolean): Unit = {
    val (button, gap) = (6f * ImGui.getFontSize, ImGui.getStyle.getItemSpacingX)
    ImGui.setNextItemWidth(-2 * (button + gap))
    idle = if (!isFree || ImGui.isAnyItemActive) 0 else idle + 1
    // it comes to the field a turn later, and asked for in each it would begin anew
    if (idle % 8 == 1) ImGui.setKeyboardFocusHere()
    if (ImGui.inputTextWithHint(s"##typed$field", if (question.isOfFolder) "the name of a new folder, or a path; nothing for this folder" else if (question.isSaving) "a name, or a path" else "a part of a name, or a path", typed, ImGuiInputTextFlags.AutoSelectAll)) {
      problem = ""
      at = if (question.isSaving || typed.get.isBlank || isPath || left.isEmpty) -1 else 0
      goesToLine = at >= 0
    }
    ImGui.sameLine()
    if (ImGui.button(question.verb, button, 0f)) answer(question)
    see(question.verb)
    ImGui.sameLine()
    if (ImGui.button("Cancel", button, 0f)) giveUp()
    see("Cancel")
    if (problem.isEmpty) ImGui.textDisabled(hint(question)) else SidePanel.warn(problem)
  }

  private def hint(question: FileQuestion): String =
    if (question.isOfFolder) {
      val path = typedPath
      if (path != null && Files.isDirectory(path)) s"Enter goes into ${FileNames.nameOf(path)}, Esc goes back"
      else s"Enter takes ${FileNames.shortened(if (path == null) folder else path, FileWindow.mostLetters)}${if (path == null) "" else ", a new folder"}; Esc goes back"
    }
    else if (question.isSaving) "Enter saves, Esc goes back"
    else "a double click or Enter opens, the arrows go through the list, Esc goes back"

  private def answerKeys(question: FileQuestion): Unit = {
    def isPressed(key: Int, repeats: Boolean = false): Boolean = ImGui.isKeyPressed(key, repeats)

    if (isPressed(ImGuiKey.Escape)) {
      hasKeyDown = true
      giveUp()
    } else if (isPressed(ImGuiKey.Enter) || isPressed(ImGuiKey.KeypadEnter)) {
      hasKeyDown = true
      answer(question)
    } else {
      val step = (if (isPressed(ImGuiKey.DownArrow, repeats = true)) 1 else 0) - (if (isPressed(ImGuiKey.UpArrow, repeats = true)) 1 else 0)
      if (step != 0 && left.nonEmpty) {
        choose(question, Math.clamp(at + step, 0, left.size - 1))
        goesToLine = true
      }
    }
  }

  /** for saving a file gives its name */
  private def choose(question: FileQuestion, i: Int): Unit = {
    at = i
    if (question.isSaving && !left(i).isFolder) write(left(i).name)
  }

  /** What is typed is a path if there is such a one, else the line that is chosen counts. */
  private def answer(question: FileQuestion): Unit = {
    val path = typedPath
    val chosen = if (at >= 0 && at < left.size) left(at) else null
    if (chosen != null && question.isSaving && chosen.isFolder) goTo(question, chosen.path)
    else if (path != null && Files.isDirectory(path)) {
      goTo(question, path)
      if (question.isSaving) write("")
    }
    else if (path != null && question.isOfFolder) takeNew(question, path)
    else if (path == null && question.isOfFolder) take(question, folder)
    else if (path != null && question.isSaving) save(question, path)
    else if (path != null && Files.isRegularFile(path)) take(question, path)
    else if (chosen != null) enter(question, chosen)
    else problem = if (path == null) "choose a file, or type its name" else s"there is no file $path"
  }

  private def enter(question: FileQuestion, entry: FolderEntry): Unit =
    if (entry.isFolder) goTo(question, entry.path) else if (question.isSaving) save(question, entry.path) else take(question, entry.path)

  private def save(question: FileQuestion, path: Path): Unit = {
    val file = if (FileNames.isScene(path)) path else path.resolveSibling(s"${FileNames.nameOf(path)}${FileNames.scene}").nn
    if (!Files.isDirectory(file.getParent)) problem = s"there is no folder ${file.getParent}"
    else if (Files.exists(file)) menu.open(s"${FileNames.nameOf(file)} is there already:", ArraySeq(
      MenuChoice("Choose another name")(()),
      MenuChoice("Write over it")(take(question, file))))
    else take(question, file)
  }

  private def takeNew(question: FileQuestion, folder: Path): Unit =
    if (Files.exists(folder)) problem = s"$folder is a file"
    else if (!Files.isDirectory(folder.getParent)) problem = s"there is no folder ${folder.getParent}"
    else take(question, folder)

  /** closed first: it may be asked something else by that */
  private def take(question: FileQuestion, file: Path): Unit = {
    asked = null
    val why = question.take(file)
    if (why != null) {
      asked = question
      problem = why
    }
  }

  /** null for nothing that could be one */
  private def typedPath: Path | Null = {
    val text = typed.get.trim.nn.stripPrefix("\"").stripSuffix("\"").stripPrefix("'").stripSuffix("'")
    val whole = if (text == "~" || text.startsWith("~/")) System.getProperty("user.home") + text.drop(1) else text
    if (whole.isEmpty) null
    else try folder.resolve(whole).normalize catch { case _: InvalidPathException => null }
  }

  /** and no part of a name */
  private def isPath: Boolean = typed.get.exists(letter => letter == '/' || letter == '\\')

  private def left: ArraySeq[FolderEntry] =
    if (asked == null || asked.nn.isSaving || isPath) entries else entries.filter(_.name.toLowerCase.contains(typed.get.trim.nn.toLowerCase))

  /** of the last item of ImGui */
  private def see(name: String): Unit = if (ImGui.isItemHovered(ImGuiHoveredFlags.AllowWhenDisabled)) wasUnder = name
}


private object FileWindow {
  /** in heights of a letter */
  private inline val width = 48f
  private inline val height = 32f
  /** of a path in the line below */
  private inline val mostLetters = 55
  /** bytes of a path */
  private inline val longest = 4096
  /** that do something here and shut it */
  private val keys = Array(ImGuiKey.Escape, ImGuiKey.Enter, ImGuiKey.KeypadEnter)

  /** the folder itself, that around it, and so to the root */
  private def upFrom(folder: Path): ArraySeq[Path] = ArraySeq.unfold[Path, Path | Null](folder)(at => if (at == null) None else Some((at, at.getParent)))
}


/** @param verb     on the button that does it
 *  @param isWanted whether a file is shown; null if a folder is asked for
 *  @param kinds    of files that are wanted, for people
 *  @param isSaving a name may be a new one
 *  @param take     does what is asked, and tells why it could not be done; null if it was */
private final class FileQuestion(val title: String, val verb: String, val isWanted: (Path => Boolean) | Null, kinds: String, val isSaving: Boolean, val take: Path => String | Null) {
  def isOfFolder: Boolean = isWanted == null

  /** for people */
  def whyEmpty: String = if (isOfFolder) "no folder in this one" else s"no folder here, and no $kinds"
}


private object FileQuestion {
  given CanEqual[FileQuestion | Null, Null] = CanEqual.derived
}
