package me.kright.prostor.editor

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.engine.{AppEye, ProstorApp}
import me.kright.prostor.engine.camera.OrbitView
import me.kright.prostor.engine.handle.PlaceMotion
import me.kright.prostor.view.{Camera, Viewpoint}
import me.kright.prostor.scenefile.{Layout, LayoutException, LayoutLamp, LayoutShape, LayoutThing}
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*

import java.io.IOException
import java.nio.file.Path
import scala.collection.immutable.ArraySeq

/** A scene that is built: its parts, their keys, and whose the mouse is.
 *
 * @param scene  is closed with it
 * @param props  the folder of what Shift+A offers; null for that of the scene
 * @param files  asks for a name
 * @param recent is told where the scene was saved
 * @param collector goes on when the desk is closed */
private[editor] final class SceneDesk(app: ProstorApp, private[editor] val scene: EditedScene, props: Path | Null, kinds: ModelKinds, eye: AppEye, camera: EditorCamera, menu: ChoiceMenu, files: FileWindow, recent: RecentFiles, collector: SceneCollector, side: SidePanel,
                      tell: String => Unit) extends EditorDesk {
  private val light = new SceneEye(app, eye, scene)
  private val sky = new SkyFields(scene)
  private[editor] val chosen = new ChosenThings
  private[editor] val states = new ThingStates(app, scene)
  private[editor] val sight = new ThingSight(app, scene, states)
  private[editor] val hands = new ThingHands(app, scene, chosen)
  private[editor] val hanging = new HangingThing(app, scene, sight, chosen)
  private[editor] val choosing = new ChoosingMouse(app)
  private[editor] val panel = new ScenePanel(scene, chosen, states, side)
  private[editor] val shelf = new PropShelf(scene, props, kinds, tell)
  private val edits = new ThingEdits(scene, chosen, states, tell)
  private val boxes = new ChosenBoxes(app, scene, chosen, states, sight)
  private val marks = new LampMarks(app, scene, chosen, states)
  private val drop = new ThingDrop(app, scene, sight)
  private[editor] val dropped = new DroppedModels(app, scene, kinds, sight, drop, chosen, camera, tell)
  private var lastClick: SceneClick | Null = null
  /** where the eye was before the chosen were looked at alone, null while all are seen */
  private var viewOfAll: OrbitView | Null = null
  scene.onShow = () => {
    chosen.follow(scene.standing.layout)
    states.renew()
  }
  states.lockGround()
  // of a lamp in its lantern, and of a cone that goes on under the floor
  app.lines.hidden = 0.3

  override def parts: ArraySeq[MenuPart] = {
    import EditorMenu.*
    ArraySeq(
      MenuPart(File)(
        EditorCommand("Save", KeyChord.ctrl(GLFW_KEY_S))(save(() => ())),
        EditorCommand("Save as…", KeyChord(GLFW_KEY_S, isCtrl = true, isShift = true))(askForName(() => ())),
        EditorCommand("Collect into a folder…")(collector.ask(scene)).unless(collector.whyNotNow)),
      MenuPart(Edit)(
        EditorCommand("Undo", KeyChord.ctrl(GLFW_KEY_Z))(edits.undo()).detailed(scene.lastStep).unless(if (scene.lastStep == null) "nothing to undo" else null),
        EditorCommand("Redo", KeyChord(GLFW_KEY_Z, isCtrl = true, isShift = true))(edits.redo()).detailed(scene.undoneStep).unless(if (scene.undoneStep == null) "nothing to do again" else null)),
      MenuPart(View)(
        EditorCommand("The panel of numbers", KeyChord(GLFW_KEY_N))(panel.isOpen = !panel.isOpen).ticked(panel.isOpen),
        EditorCommand("The chosen alone", KeyChord(GLFW_KEY_SLASH), KeyChord(GLFW_KEY_KP_DIVIDE))(turnAlone()).ticked(viewOfAll != null).unless(if (viewOfAll == null) whyNoneChosen else null)),
      MenuPart(Select)(
        EditorCommand("All", KeyChord(GLFW_KEY_A))(edits.chooseAll()),
        EditorCommand("None", KeyChord.alt(GLFW_KEY_A))(chosen.choose(ArraySeq.empty)).unless(whyNoneChosen),
        EditorCommand("By a rectangle", KeyChord(GLFW_KEY_B))(choosing.awaitsRectangle = true),
        ofChosen("All of its group", KeyChord.shift(GLFW_KEY_G))(edits.chooseGroups()),
        new EngineKeys("click, with Shift", "chooses, one more; a second click takes what is behind"),
        new EngineKeys("a drag, with Shift, Ctrl", "what touches the rectangle, behind others too; one more, less")),
      MenuPart(Add)(
        EditorCommand.oneOf("Add, by a part of its name…", "add:", menu, KeyChord.shift(GLFW_KEY_A))(ShapeShelf.choices(hangShape) ++ LampShelf.choices(hangLamp) ++ shelf.choices(hang)),
        new EngineKeys("files let go over the window", s"models from the desktop, ${kinds.text}: things where the mouse is")),
      MenuPart(Object)(
        ofChosen("Move", KeyChord(GLFW_KEY_G))(begin(PlaceMotion.Move)),
        ofChosen("Rotate", KeyChord(GLFW_KEY_R))(begin(PlaceMotion.Turn)),
        EditorCommand("Scale", KeyChord(GLFW_KEY_S))(begin(PlaceMotion.Scale)).unless(whyNoSize),
        new EngineKeys("then X, Y, Z", "along an axis, y is up; again: of the thing; with Shift: all but it. After S for shapes, which have three sizes"),
        new EngineKeys("then digits", "so many metres, degrees, times; Enter or a click keeps, Esc or the right button gives back"),
        new EngineKeys("with Ctrl, Shift", "by steps, finely"),
        new EngineKeys("the balls of a shape", "each pulls a side, the opposite one stays; with Ctrl to whole metres"),
        new EngineKeys("the ball of a lamp", "opens its cone; with Ctrl by 5 degrees")),
      MenuPart(Object, "Back to")(
        ofChosen("The middle of the world", KeyChord.alt(GLFW_KEY_G))(edits.change("move to the middle")(_.copy(at = Pga3dPoint(0, 0, 0)))),
        ofChosen("Not turned", KeyChord.alt(GLFW_KEY_R))(edits.change("turn back")(_.copy(yaw = 0, pitch = 0, bank = 0))),
        ofChosen("Its own size", KeyChord.alt(GLFW_KEY_S))(edits.change("scale back")(_.copy(scale = 1)))),
      MenuPart(Object, "Handles and axes")(
        EditorCommand.oneOf("Which handles there are", "handles:", menu, KeyChord.shift(GLFW_KEY_SPACE))(kindsOfHandles),
        EditorCommand.oneOf("Whose axes they have", "the arrows go along the axes", menu, KeyChord(GLFW_KEY_COMMA))(axes)),
      MenuPart(Object)(
        ofChosen("Down to what is below", KeyChord(GLFW_KEY_END))(tell(drop.drop(chosen))),
        ofChosen("Duplicate and move", KeyChord.shift(GLFW_KEY_D), KeyChord.alt(GLFW_KEY_D))(copy()),
        ofChosen("Rename…", KeyChord(GLFW_KEY_F2))(menu.open(s"a new name of ${chosen.active}:", names(_))),
        ofChosen("Into a group…", KeyChord(GLFW_KEY_M))(menu.open(s"$chosen into the group:", groups(_)))),
      MenuPart(Object)(
        ofChosen("Hide", KeyChord(GLFW_KEY_H))(edits.hide()),
        ofChosen("Hide the others", KeyChord.shift(GLFW_KEY_H))(edits.hideOthers()),
        EditorCommand("Show all that is hidden", KeyChord.alt(GLFW_KEY_H))(edits.showAll()).unless(if (states.hiddenNames.isEmpty) "nothing is hidden" else null),
        ofChosen("Lock", KeyChord(GLFW_KEY_L))(edits.lock()),
        EditorCommand("Unlock all", KeyChord.alt(GLFW_KEY_L))(edits.unlockAll()).unless(if (states.lockedNames.isEmpty) "nothing is locked" else null)),
      MenuPart(Object)(
        ofChosen("Delete", KeyChord(GLFW_KEY_DELETE))(edits.delete()),
        ofChosen("Delete, asked before…", KeyChord(GLFW_KEY_X))(askToDelete())),
      MenuPart.ofFields(Sky)(sky.draw())(
        EditorCommand("An hour later", KeyChord(GLFW_KEY_RIGHT_BRACKET))(turnSun(1)),
        EditorCommand("An hour earlier", KeyChord(GLFW_KEY_LEFT_BRACKET))(turnSun(-1))))
  }

  override def file: Path | Null = scene.file

  override def name: String = scene.name

  override def folder: Path = scene.layout.folder

  override def advice: String = "The menus at the top have all there is. Add puts a thing, a click chooses it, its arrows move it, Ctrl+S saves"

  /** without the ground and what is hidden, if there is anything else */
  override def box: Pga3dAABB | Null = {
    val names = ArraySeq.from(scene.standing.layout.things.keysIterator).filter(!states.isHidden(_))
    val free = names.filter(!states.isLocked(_))
    sight.around(if (free.isEmpty) names else free)
  }

  /** from above, for what stands behind */
  override def firstSight: Pga3dVector = Pga3dVector(-0.7, 0.7, 1)

  override def chosenBox: Pga3dAABB | Null = sight.around(chosen.names)

  override def followFiles(): Unit = {
    if (!isBusy) scene.follow()
    dropped.follow(isFree = !isBusy && !menu.isOpen && !files.isOpen)
  }

  override def followLight(): Unit = light.follow()

  override def goOnFromBar(viewpoint: Viewpoint): Unit = if (hands.isHeld) hands.goOnFromBar(viewpoint)

  override def isBusy: Boolean = hanging.isOpen || dropped.isOpen || hands.isHeld || choosing.isBusy

  override def doing: String =
    if (hanging.isOpen) hanging.text
    else if (dropped.isOpen) dropped.text
    else if (hands.isHeld) hands.text
    else if (choosing.awaitsRectangle) "a rectangle: drag with the left button, Esc gives it up"
    else ""

  override def follow(viewpoint: Viewpoint): Unit = {
    if (hanging.isOpen) hanging.follow(viewpoint)
    else if (!dropped.isOpen) {
      if (!choosing.isBusy) hands.follow(viewpoint)
      if (!hands.isHeld) {
        choosing.follow(isFree = !hands.isUnderMouse)
        if (hands.isClicked || choosing.end == ChoosingEnd.Click) click(viewpoint)
        else if (choosing.end == ChoosingEnd.Rectangle) chooseWithin(viewpoint)
      }
    }
  }

  override def title: String = {
    val active = chosen.active
    if (active == null) ""
    else {
      val group = scene.standing.layout.thing(active).group
      s"${if (group == null) "" else s"$group | "}$active${if (chosen.names.size == 1) "" else s", the last of ${chosen.names.size}"}"
    }
  }

  override def draw(viewpoint: Viewpoint): Double = {
    sky.follow()
    if (sight.areMarksShown) {
      boxes.draw()
      marks.draw(hanging.hanging)
    }
    if (!hanging.isOpen) hands.draw(viewpoint)
    choosing.draw()
    panel.draw()
  }

  override def hasChanges: Boolean = scene.hasChanges

  override def save(done: () => Unit): Unit = {
    if (scene.file == null) askForName(done)
    else if (scene.isOverwritten) menu.open(s"${scene.name} was written by another program:", ArraySeq(
      MenuChoice("Read it anew, what is here is a step of undo")(scene.readAnew()),
      MenuChoice("Write over it")(write(done)),
      MenuChoice("Leave both as they are")(())))
    else write(done)
  }

  override def close(): Unit = scene.close()

  private def write(done: () => Unit): Unit = {
    val why = write(scene.file.nn, done)
    if (why != null) tell(why)
  }

  /** @return why it is not saved, null if it is */
  private def write(file: Path, done: () => Unit): String | Null =
    try {
      scene.saveAs(file)
      recent.add(file)
      tell(s"saved, ${scene.layout.things.size} things in $file")
      done()
      null
    } catch {
      case e: IOException => s"not saved, $file cannot be written: $e"
      case _: IllegalArgumentException => s"not saved, no way leads from ${file.getParent} to the models of the scene: they are on another drive"
    }

  private def askForName(done: () => Unit): Unit = files.askToSave(folder, if (scene.file == null) "scene.jsonl" else scene.name)(write(_, done))

  private def click(viewpoint: Viewpoint): Unit = {
    val input = app.input
    val before = lastClick
    val isAgain = before != null && !input.isShiftDown && before.isAt(input.x, input.y, viewpoint) && chosen.names == before.passed.takeRight(1)
    // an agent may have taken some away since
    val passed = if (isAgain) before.nn.passed.filter(scene.layout.things.contains) else ArraySeq.empty[String]
    val behind = sight.at(viewpoint, input.x, input.y, without = passed)
    // all were passed: from the front again
    val isAround = behind == null && passed.nonEmpty
    val found = if (isAround) sight.at(viewpoint, input.x, input.y, without = ArraySeq.empty) else behind
    if (!input.isShiftDown) chosen.choose(ArraySeq.from(Option(found)))
    else if (found != null) chosen.turn(found)
    lastClick = new SceneClick(input.x, input.y, viewpoint.groups(0).cameras(0), (if (isAround) ArraySeq.empty[String] else passed) ++ ArraySeq.from(Option(found)))
  }

  private def chooseWithin(viewpoint: Viewpoint): Unit = {
    val input = app.input
    val found = sight.within(viewpoint, choosing.fromX, choosing.fromY, input.x, input.y)
    if (input.isShiftDown) chosen.add(found) else if (input.isCtrlDown) chosen.remove(found) else chosen.choose(found)
  }

  private def ofChosen(name: String, chords: KeyChord*)(run: => Unit): EditorCommand = EditorCommand(name, chords*)(run).unless(whyNoneChosen)

  private def whyNoneChosen: String | Null = if (chosen.isEmpty) "nothing is chosen: a click on a thing does it, A chooses all" else null

  private def whyNoSize: String | Null =
    if (chosen.names.size == 1 && scene.layout.thing(chosen.names(0)).lamp != null)
      s"${chosen.names(0)} is a lamp and has no size: the ball at the edge of its cone opens it, its strength is in the panel, N"
    else whyNoneChosen

  /** @param model null for a place without one */
  private def hang(layout: Layout, model: String | Null): Unit =
    hanging.begin(layout, new LayoutThing(layout.newName(if (model == null) "place" else model), model, at = Pga3dPoint(0, 0, 0)), camera.viewpoint)

  private def hangShape(kind: String, shape: LayoutShape): Unit =
    hanging.begin(scene.layout, LayoutThing(scene.layout.newName(kind), shape, Placement.id), camera.viewpoint)

  private def hangLamp(lamp: LayoutLamp): Unit =
    hanging.begin(scene.layout, LayoutThing(scene.layout.newName("lamp"), lamp, Placement.at(0, 0, 0, pitch = -Math.PI / 2)), camera.viewpoint)

  private def begin(motion: PlaceMotion): Unit = hands.begin(motion, camera.viewpoint, scene.layout, s"${motion.toString.toLowerCase} $chosen")

  private def copy(): Unit = {
    val step = s"copy $chosen"
    hands.begin(PlaceMotion.Move, camera.viewpoint, edits.copy(), step)
  }

  private def askToDelete(): Unit = menu.open("sure?", ArraySeq(MenuChoice(s"Delete $chosen")(edits.delete())))

  private def axes: ArraySeq[MenuChoice] = ArraySeq(
    MenuChoice("of the world", isNow = !hands.isAlongThing)(hands.isAlongThing = false),
    MenuChoice("of the thing", isNow = hands.isAlongThing)(hands.isAlongThing = true))

  private def kindsOfHandles: ArraySeq[MenuChoice] =
    ShownHandles.values.to(ArraySeq).map(kind => MenuChoice(kind.title, isNow = hands.shown == kind)(hands.shown = kind))

  private def names(typed: String): ArraySeq[MenuChoice] = {
    val name = typed.trim.nn
    if (name.isEmpty) ArraySeq.empty
    else if (scene.layout.things.contains(name)) ArraySeq(MenuChoice(s"there is a thing '$name' already")(()))
    else ArraySeq(MenuChoice(name)(edits.rename(name)))
  }

  private def groups(typed: String): ArraySeq[MenuChoice] = {
    val known = ArraySeq.from(scene.layout.things.valuesIterator.flatMap(thing => Option(thing.group))).distinct.sorted
    val name = typed.trim.nn
    val added = if (name.isEmpty || known.contains(name)) ArraySeq.empty[MenuChoice] else ArraySeq(MenuChoice(name, "a new one")(regroup(name)))
    val none = if (known.isEmpty) ArraySeq.empty[MenuChoice] else ArraySeq(MenuChoice("none", "of no group")(regroup(null)))
    ChoiceMenu.having(known.map(group => MenuChoice(group)(regroup(group))) ++ none, typed) ++ added
  }

  private def regroup(group: String | Null): Unit = edits.change(if (group == null) "out of groups" else s"into $group")(_.copy(group = group))

  private def turnAlone(): Unit = {
    val before = viewOfAll
    if (before != null) {
      viewOfAll = null
      states.together()
      camera.orbit.glideTo(before)
    } else {
      viewOfAll = camera.orbit.view
      states.leaveAlone(chosen.names)
      camera.glideTo(chosenBox.nn)
      tell(s"$chosen alone; / shows the others again")
    }
  }

  private def turnSun(hours: Int): Unit = {
    val sky = EditedScene.skyOf(scene.layout)
    val hour = SkyFields.rounded((sky.hour + hours + 24) % 24) % 24
    val step = s"the sun of ${SkyFields.hourText(hour)}"
    scene.put(scene.layout.withSky(sky.copy(hour = hour)), step)
    tell(s"$step, a line of the scene")
  }
}


/** The last click of a [[SceneDesk]].
 *
 * @param passed what the clicks there have taken already */
private final class SceneClick(x: Double, y: Double, camera: Camera, val passed: ArraySeq[String]) {
  def isAt(x: Double, y: Double, viewpoint: Viewpoint): Boolean = Math.hypot(x - this.x, y - this.y) < 4 && viewpoint.groups(0).cameras(0) == camera
}
