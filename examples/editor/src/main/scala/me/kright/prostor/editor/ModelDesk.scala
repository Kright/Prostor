package me.kright.prostor.editor

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.engine.{AppEye, ProstorApp}
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.sky.EarthSky
import org.lwjgl.glfw.GLFW.*

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq

/** One model that is looked at.
 *
 * @param first  the file, whole and normal
 * @param recent is told of each file that is looked at */
private[editor] final class ModelDesk(app: ProstorApp, eye: AppEye, sky: EarthSky, kinds: ModelKinds, first: Path, camera: EditorCamera, recent: RecentFiles, side: SidePanel, tell: String => Unit) extends EditorDesk {
  private[editor] val looked = new LookedModel(app, first)
  private[editor] val light = new ModelLight(app, eye, sky)
  private[editor] val panel = new ModelPanel(looked, light, side)
  /** a dropped one is not seen yet */
  private var isAwaited = false
  remember()

  override def file: Path = looked.file

  override def name: String = FileNames.nameOf(file)

  override def folder: Path = file.getParent.nn

  override def parts: ArraySeq[MenuPart] = ArraySeq(
    MenuPart(EditorMenu.File)(
      new EngineKeys("a file let go over the window", s"a model from the desktop, one of ${kinds.text}: it is looked at in place of this one")),
    MenuPart(EditorMenu.View)(
      EditorCommand("The panel of the model", KeyChord(GLFW_KEY_N))(panel.isOpen = !panel.isOpen).ticked(panel.isOpen)),
    MenuPart.ofFields(EditorMenu.Sky)(panel.drawHour())(
      EditorCommand("An hour later", KeyChord(GLFW_KEY_RIGHT_BRACKET))(turnSun(1)),
      EditorCommand("An hour earlier", KeyChord(GLFW_KEY_LEFT_BRACKET))(turnSun(-1)),
      new EngineKeys("Shift+right button", "turns the sun")))

  override def advice: String = "The menus at the top have all there is. The middle button goes round, the wheel nearer, Z changes how it is drawn"

  override def box: Pga3dAABB | Null = looked.box

  /** The front looks along +z, and its right is -x. So low that the sky is seen. */
  override def firstSight: Pga3dVector = Pga3dVector(-0.7, 0.2, 1)

  override def chosenBox: Pga3dAABB | Null = looked.box

  override def followFiles(): Unit = {
    if (app.input.dropped.nonEmpty) take(new DroppedFiles(app.input.dropped, kinds))
    looked.follow(app.dt)
    val box = looked.box
    if (box != null) app.floorGrid.height = box.min.y
    if (isAwaited && box != null) {
      isAwaited = false
      camera.show(box, firstSight)
    }
  }

  override def followLight(): Unit = light.follow()

  override def goOnFromBar(viewpoint: Viewpoint): Unit = ()

  override def isBusy: Boolean = false

  override def doing: String = ""

  override def follow(viewpoint: Viewpoint): Unit = {
    val input = app.input
    if (input.isShiftDown && input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_RIGHT) && input.dx != 0) turnSun(input.dx * ModelDesk.hoursPerPixel)
  }

  override def title: String = name

  override def draw(viewpoint: Viewpoint): Double = panel.draw()

  override def hasChanges: Boolean = false

  override def save(done: () => Unit): Unit = done()

  override def close(): Unit = looked.close()

  private def take(files: DroppedFiles): Unit = {
    if (files.models.size > 1) tell("one model is looked at: drop one, or many onto a scene: New in the menu File")
    else {
      files.models.foreach { file =>
        looked.look(file)
        remember()
        isAwaited = true
      }
      if (files.refusal.nonEmpty) tell(files.refusal)
    }
  }

  /** one that is not there yet is no file that could be opened again */
  private def remember(): Unit = if (Files.isRegularFile(file)) recent.add(file)

  private def turnSun(hours: Double): Unit = {
    light.hour += hours
    tell(s"the sun of ${light.hourText}")
  }
}


private object ModelDesk {
  /** the whole day is a width of the window */
  private inline val hoursPerPixel = 0.01
}
