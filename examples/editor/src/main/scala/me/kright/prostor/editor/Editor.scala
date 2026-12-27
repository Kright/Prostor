package me.kright.prostor.editor

import imgui.ImGui
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.OrbitAxes
import me.kright.prostor.importer.ModelReader
import me.kright.prostor.natives.UserFolders
import me.kright.prostor.scenefile.{Layout, LayoutException}
import me.kright.prostor.remote.{RemoteServer, RemoteTool}
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.sky.EarthSky
import me.kright.prostor.stars.{BrightStars, MoonFace}
import org.lwjgl.glfw.GLFW.*

import java.io.IOException
import java.nio.file.{Files, Path}
import java.util.concurrent.Executor
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Looks at a model as the engine draws it, or builds a scene of many. The keys are those of Blender; the menus at the top have all there is. */
@main def edit(options: String*): Unit = Editor.run(options)


/** What the parts of the editor do in a frame, and in which order; and which file is open.
 *
 * @param sky    of the app
 * @param recent the files that the menu offers
 * @param port   of the door for an agent, 0 for any that is free
 * @param copier finds and copies files beside the loop */
final class Editor private[editor] (app: ProstorApp, sky: EarthSky, options: EditorOptions, recent: RecentFiles, port: Int = RemoteServer.usualPort, copier: Executor = Editor.threadEach) {
  /** beside the frames: 50 ms */
  private val night = app.work("the stars")(_ => (stars = BrightStars.load(), moon = MoonFace.load()))
  private[editor] val camera = new EditorCamera(app)
  private[editor] val menu = new ChoiceMenu(app)
  private[editor] val status = new StatusLine
  private val kinds = new ModelKinds(app.modelReaders)
  private[editor] val files = new FileWindow(menu, kinds)
  private[editor] val collector = app.scope(new SceneCollector(menu, files, kinds, copier, status.tell))
  private[editor] val collectWindow = new CollectWindow(collector)
  private val eye = new AppEye(app)
  private val side = new SidePanel
  private[editor] val axes = new OrbitAxes(app, camera.orbit)
  private val views = new EditorViews(app, status.tell)
  private var hasStars = false
  private var hasEnded = false

  private[editor] val door = app.scope(new AgentDoor(app, port, about, () => tools(), status.tell))
  private[editor] val doorWindow = new DoorWindow(door)
  private var opened = open(deskAtStart)
  /** gives the desk that is to come in place of this one, at the beginning of the next turn: whatever has asked for it is done with this one by then */
  private var next: (() => EditorDesk) | Null = null
  private var titleOfWindow = ""

  app.floorGrid.isShown = true
  // F2 is a name in Blender
  app.inspecting.nn.graphKey = GLFW_KEY_F4
  camera.orbit.all = () => desk.box
  camera.orbit.chosen = () => desk.chosenBox
  emulate(options.isLaptop)

  if (options.isRemote) door.open()

  private[editor] def desk: EditorDesk = opened.desk

  def keys: KeyTable = opened.keys

  private[editor] def bar: EditorBar = opened.bar

  private[editor] def help: KeyHelp = opened.help

  /** nothing is to be lost by it any more */
  def isOver: Boolean = hasEnded

  /** for an agent that has just come */
  def about: String =
    "an editor in which its owner builds a scene, and you beside them, or looks at a model alone; they may open another one at any time. Begin with `layout`, which tells what is open and its lines; " +
      "what is wrong with them is mended by `change`, not in code. Things are nodes by their names"

  /** What an agent may do beyond the tools of the engine, to the scene that is open; with a model alone they say so.
   *
   * @param patienceS seconds that a change waits for the hand of the owner */
  def tools(patienceS: Double = 15): ArraySeq[RemoteTool] = new SceneTools(app, () => desk, collector, () => inHand, status.tell, patienceS).all

  def play(): Unit = while (!isOver && app.nextFrame()) turn()

  /** from `nextFrame` to `draw`, which it calls, and the questions of an agent */
  def turn(): Unit = {
    lightStars()
    goOver()
    collector.follow(isFree = inHand == null)
    if (!takeScene()) desk.followFiles()
    showFirst()
    val window = app.windows(0)
    if (window.isCloseAsked && (desk.hasChanges || collector.isGoingOn)) {
      window.keepOpen()
      end()
    }

    val isMenuOpen = menu.isOpen
    if (isMenuOpen || bar.isOpen || files.isOpen || files.holdsKey) {
      if (!files.holdsKey) menu.follow()
      app.input.needsPointer = true
      camera.look()
    } else {
      camera.follow()
      if (!desk.isBusy || axes.isHeld) axes.follow()
      camera.look()
      if (!camera.orbit.isFlying) {
        if (!desk.isBusy) {
          if (bar.answer()) desk.goOnFromBar(camera.viewpoint) else keys.answer(app.input)
        }
        if (!menu.isOpen) desk.follow(camera.viewpoint)
      }
    }
    desk.followLight()
    bar.draw(isFree = !desk.isBusy && !menu.isOpen && !files.isOpen && !camera.orbit.isFlying)
    axes.draw(desk.title)
    axes.right = desk.draw(camera.viewpoint)
    help.draw()
    files.draw(isFree = !isMenuOpen && !menu.isOpen)
    menu.draw()
    doorWindow.draw()
    collectWindow.draw()
    status.draw(app.dt, usual = if (doing.isEmpty) desk.advice else doing, isDoing = doing.nonEmpty)
    nameWindow()
    app.draw(camera.viewpoint)
    door.answer()
  }

  private def lightStars(): Unit = {
    val loaded = night.result
    if (loaded != null && !hasStars) {
      hasStars = true
      sky.stars = loaded.stars
      sky.moonMap = loaded.moon
    }
  }

  /** what the owner is at, which a change from outside would tear; null for nothing */
  private[editor] def inHand: String | Null =
    if (menu.isOpen || bar.isOpen || bar.isAboutToRun) "has a menu open"
    else if (files.isOpen) "chooses a file"
    else if (next != null) "opens another file"
    else if (desk.isBusy) s"is at something${if (desk.doing.isEmpty) "" else s", \"${desk.doing}\""}"
    else if (ImGui.isAnyItemActive) "has a field of a panel in hand"
    else null

  private def doing: String =
    if (camera.orbit.isFlying) "W A S D and the mouse fly, E and Q up and down, Shift faster, the wheel changes the speed      a click stays here, Esc goes back" else desk.doing

  private def partsOfFiles: ArraySeq[MenuPart] = {
    import EditorMenu.File
    ArraySeq(MenuPart(File)(
      EditorCommand("New", KeyChord.ctrl(GLFW_KEY_N))(beginNew()),
      EditorCommand("Open…", KeyChord.ctrl(GLFW_KEY_O))(files.askToOpen(desk.folder)(openOrTell)),
      EditorCommand.oneOf("Open recent", "a recent file:", menu, KeyChord(GLFW_KEY_O, isCtrl = true, isShift = true))(recentFiles).unless(if (recentKnown.isEmpty) "no file was opened yet that is there still" else null),
      new EngineKeys("a scene let go over the window", "a .jsonl from the desktop, alone: it is opened")))
  }

  /** those that any desk has */
  private def parts: ArraySeq[MenuPart] = {
    import EditorMenu.*
    val orbit = camera.orbit
    ArraySeq(
      MenuPart(Edit)(
        EditorCommand("Laptop: no middle button, no numpad")(emulate(!orbit.emulatesNumpad)).ticked(orbit.emulatesNumpad),
        EditorCommand("Remote, a door for an agent")(turnDoor()).ticked(door.isOpen)),
      MenuPart(View)(
        EditorCommand("Overlays: the grid and the marks", KeyChord(GLFW_KEY_Z, isShift = true, isAlt = true)) { app.floorGrid.isShown = !app.floorGrid.isShown }.ticked(app.floorGrid.isShown),
        EditorCommand.oneOf("Viewport shading", "viewport shading:", menu, KeyChord(GLFW_KEY_Z))(views.choices)),
      MenuPart(Help)(
        EditorCommand("Look for a command", KeyChord(GLFW_KEY_F3))(menu.open("a command:", keys.choices)),
        EditorCommand("All keys")(help.turn()).ticked(help.isOpen)))
  }

  /** what `AppInspector` does by keys of its own */
  private def partsOfEngine: ArraySeq[MenuPart] = {
    val inspector = app.inspecting.nn
    ArraySeq(
      MenuPart(EditorMenu.View)(
        EditorCommand.ofBrick("Full screen", "F11")(inspector.turnFullScreen()).ticked(inspector.isFullScreen),
        EditorCommand.ofBrick("Times, memory, settings", "F1") { inspector.showsPanels = !inspector.showsPanels }.ticked(inspector.showsPanels),
        EditorCommand.ofBrick("Frame graph", "F4") { inspector.showsGraph = !inspector.showsGraph }.ticked(inspector.showsGraph)),
      MenuPart(EditorMenu.File)(
        EditorCommand.ofBrick("Save a picture", "F12")(status.tell(s"the picture is ${inspector.savePicture()}"))),
      MenuPart(EditorMenu.File)(
        EditorCommand("Quit", KeyChord.ctrl(GLFW_KEY_Q))(end())))
  }

  private def emulate(isLaptop: Boolean): Unit = {
    camera.orbit.emulatesMiddleButton = isLaptop
    camera.orbit.emulatesNumpad = isLaptop
  }

  private def turnDoor(): Unit =
    if (door.isOpen) {
      door.close()
      status.tell("the door is shut, no agent comes in")
    } else {
      door.open()
      if (door.isOpen) doorWindow.show()
    }

  /** the first box there is, and that of the first turn in which nothing is awaited any more */
  private def showFirst(): Unit = if (!opened.isFound) {
    val box = desk.box
    if (box != null) {
      camera.show(box, desk.firstSight)
      opened.isFound = !app.loading.isGoingOn
    }
  }

  private def end(): Unit =
    if (collector.isGoingOn) menu.open("a scene is being collected:", ArraySeq(
      MenuChoice("Go on")(()),
      MenuChoice("Quit and give it up")(leave("quit") { hasEnded = true })))
    else leave("quit") { hasEnded = true }

  /** once nothing is lost by it
   *
   * @param what is done then, "quit" */
  private def leave(what: String)(go: => Unit): Unit =
    if (!desk.hasChanges) go
    else menu.open("what was changed is not saved:", ArraySeq(
      MenuChoice(s"Save and $what")(desk.save(() => go)),
      MenuChoice(s"${what.capitalize} without it")(go),
      MenuChoice("Go on")(())))

  /** What the program was started with. A scene that cannot be read ends it: nothing is open to go back to. */
  private def deskAtStart: EditorDesk = {
    val named = options.file
    if (named == null) {
      val last = recent.there.find(FileNames.isScene)
      deskOf(null, EditedScene.empty(last.fold(Path.of("").toAbsolutePath.nn)(_.getParent.nn)))
    } else {
      val file = named.toAbsolutePath.normalize
      if (FileNames.isScene(file)) deskOf(file, if (Files.exists(file)) Layout.read(file) else EditedScene.empty(file.getParent.nn)) else deskOf(file)
    }
  }

  private def deskOf(file: Path | Null, layout: Layout): EditorDesk = {
    if (file != null && Files.exists(file)) recent.add(file)
    new SceneDesk(app, new EditedScene(app, layout, file, status.tell), options.models, kinds, eye, camera, menu, files, recent, collector, side, status.tell)
  }

  /** @param model whole and normal */
  private def deskOf(model: Path): EditorDesk = new ModelDesk(app, eye, sky, kinds, model, camera, recent, side, status.tell)

  private def open(desk: EditorDesk): OpenedDesk = {
    val keys = new KeyTable(partsOfFiles ++ desk.parts ++ parts ++ EditorCameraKeys.parts(camera, desk) ++ partsOfEngine, AbsentKeys.all, status.tell)
    new OpenedDesk(desk, keys, new EditorBar(app, keys, door, doorWindow), new KeyHelp(keys))
  }

  /** What the desk before leaves behind is as at the start: nothing of it is seen in the light of the new one. */
  private def goOver(): Unit = {
    val make = next
    next = null
    if (make != null) {
      desk.close()
      app.floorGrid.height = 0
      sky.heavens = ModelLight.heavensAt(ModelLight.first)
      camera.orbit.isOrthographic = false
      opened = open(make())
      eye.jump()
    }
  }

  private def beginNew(): Unit = {
    val folder = desk.folder
    leave("begin a new one") { next = () => deskOf(null, EditedScene.empty(folder)) }
  }

  /** A scene or a model in place of what is open, after a question if something would be lost.
   *
   * @param file whole and normal
   * @return why it cannot be, for people, and then nothing is asked */
  private def openOrTell(file: Path): String | Null =
    if (!Files.isRegularFile(file)) s"there is no file $file"
    else if (kinds.has(file)) {
      leave("open another") { next = () => deskOf(file) }
      null
    } else if (!FileNames.isScene(file)) s"${FileNames.nameOf(file)} is neither a scene, ${FileNames.scene}, nor a model, ${kinds.text}"
    else read(file) match {
      case Left(why) => why
      case Right(_) =>
        // once more: the answer may be to save, into this very file
        leave("open another")(read(file) match {
          case Left(why) => status.tell(why)
          case Right(layout) => next = () => deskOf(file, layout)
        })
        null
    }

  /** @return or why not, for people */
  private def read(file: Path): Either[String, Layout] =
    try Right(Layout.read(file)) catch { case e @ (_: LayoutException | _: IOException) => Left(s"$file cannot be read: ${e.getMessage}") }

  /** an editor of another program, with readers of its own, has the same list */
  private def recentKnown: ArraySeq[Path] = recent.there.filter(file => FileNames.isScene(file) || kinds.has(file))

  private def recentFiles: ArraySeq[MenuChoice] = recentKnown.map { file =>
    val kind = if (FileNames.isScene(file)) "scene" else "model"
    MenuChoice(FileNames.nameOf(file), hint = s"${FileNames.shortened(file.getParent.nn, Editor.mostLetters)}  $kind", otherNames = s"$kind $file") {
      val why = openOrTell(file)
      if (why != null) status.tell(why)
    }
  }

  /** @return whether a scene was let go over the window */
  private def takeScene(): Boolean = {
    val scene = if (app.input.dropped.isEmpty) null else new DroppedFiles(app.input.dropped, kinds).scene
    if (scene != null) {
      val why = if (inHand == null) openOrTell(scene) else "not taken: end what is under way first, or give it up with Esc"
      if (why != null) status.tell(why)
    }
    scene != null
  }

  /** as that of any program that has a file open: a star for what is not saved */
  private[editor] def windowTitle: String = s"${if (desk.hasChanges) "* " else ""}${desk.name} – ${app.title}"

  private def nameWindow(): Unit = if (windowTitle != titleOfWindow) {
    titleOfWindow = windowTitle
    val window = app.window
    if (window != null) glfwSetWindowTitle(window.handle, titleOfWindow)
  }
}


object Editor {
  /** All of `main`, for a program that opens the editor with what is its own: returns when that is closed.
   *
   * @param options of the command line, [[EditorOptions.usage]] and those of a [[HeadlessRun]]
   * @param readers of files of formats of the program, beside glTF
   * @param types   of materials that these readers make */
  def run(options: Seq[String], readers: ArraySeq[ModelReader] = ArraySeq.empty, types: ArraySeq[MaterialType[?]] = ArraySeq.empty): Unit = {
    val (run, own) = HeadlessRun.split(options)
    val known = EditorOptions.of(own)
    if (known == null) println(EditorOptions.usage)
    else {
      val sky = ModelLight.newSky
      Using.resource(new ProstorApp("Prostor editor", 1600, 900, run, inspector = true, hasRays = true, environment = sky, readers = readers, types = types,
        startWith = limits => limits.withRaysIfDiscrete(AppSettings()))) { app =>
        val recent = new RecentFiles(if (run == null) UserFolders.ofEngine.state.resolve("recent-scenes") else null)
        val editor = try new Editor(app, sky, known, recent) catch {
          case e: LayoutException => println(e.getMessage); null
          case e: IOException => println(s"${known.file} cannot be read: ${e.getMessage}"); null
        }
        if (editor != null) editor.play()
      }
    }
  }

  /** letters of a folder in the list of recent files */
  private inline val mostLetters = 30

  private val threadEach: Executor = task => { val _ = Thread.ofPlatform().nn.daemon().nn.name("copies").nn.start(task) }
}


/** What is open, with what is made of its commands: another file has all of it anew. */
private final class OpenedDesk(val desk: EditorDesk, val keys: KeyTable, val bar: EditorBar, val help: KeyHelp) {
  /** the camera has seen the whole of it */
  var isFound = false
}
