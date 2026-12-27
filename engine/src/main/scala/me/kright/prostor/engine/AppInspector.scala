package me.kright.prostor.engine

import imgui.ImGui
import imgui.`type`.ImBoolean
import me.kright.prostor.engine.panel.{MonitorsPanel, PanelPlace, ScenePanel, SettingsPanel, SkyPanel, SmokePanel}
import me.kright.prostor.view.Environment
import me.kright.prostor.monitors.WindowSpread
import me.kright.prostor.inspector.{DeviceMemory, FrameGraph, FrameGraphPanel, FrameImage, FrameTimes, ObservedFrame}
import me.kright.prostor.sky.EarthSky
import me.kright.prostor.smoke.Smoke
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanImage}
import org.lwjgl.glfw.GLFW.*

import java.nio.file.Path
import scala.reflect.ClassTag

/** F1: the times of a frame, the memory of the device, an image of the frame, the settings of the app and of its smoke, what its scene draws, the hour and the clouds of its sky,
 * in panels, each of which can be opened alone too: `show(AppPanel.Sky)`. F2: the graph of the frame, its passes with what they read and leave. F11, and Alt with Enter: full screen, three monitors
 * where they stand in a row, and back.
 * F12: the frame seen last as a png file, with its times beside it, and the graph of the next as text.
 *
 * @param pictures the folder for F12 */
final class AppInspector(app: ProstorApp, pictures: Path = Path.of("pictures")) extends AutoCloseable {
  import app.given

  private val times = new FrameTimes(app.frames.history)
  private val memory = new DeviceMemory
  private val settings = new SettingsPanel(app)
  val scene: ScenePanel = new ScenePanel(app)
  private val smoke = panelOf[Smoke, SmokePanel](new SmokePanel(_))
  private val sky = panelOf[EarthSky, SkyPanel](new SkyPanel(_))
  private val monitors = new MonitorsPanel(app)
  private val places = AppPanel.values.map(_ => new PanelPlace(app))
  private val open = AppPanel.values.map(_ => new ImBoolean(false))
  /** by `GLFW_KEY_…`, for a game that wants these keys for its own */
  var panelsKey: Int = GLFW_KEY_F1
  var graphKey: Int = GLFW_KEY_F2
  /** as it is when the picture is finished, or at the first `record` of a program in the body of `draw`, between two passes */
  val image: FrameImage = new FrameImage(app.glsl, scaleOf)
  image.choose(app.picture.resolved.label)

  val graph: FrameGraphPanel = new FrameGraphPanel(app.glsl, app.frames.history, scaleOf)

  /** of the images, cd/m² */
  private var white = (1.0 / app.exposure).toFloat
  image.luminanceRange.set(0.0, white)
  graph.viewer.luminanceRange.set(0.0, white)
  /** of the frame that is to be printed */
  private var asked: ObservedFrame | Null = null

  def shows(panel: AppPanel): Boolean = open(panel.ordinal).get

  /** what the app has nothing for stays away */
  def show(panel: AppPanel, isShown: Boolean = true): Unit = {
    open(panel.ordinal).set(isShown && isThere(panel))
  }

  /** whether any but the graph is open; when it is set all of them, and the monitors only go */
  def showsPanels: Boolean = {
    var i = 0
    while (i < open.length && (i == AppPanel.Graph.ordinal || !open(i).get)) i += 1
    i < open.length
  }

  def showsPanels_=(areShown: Boolean): Unit =
    for (panel <- AppPanel.values if panel != AppPanel.Graph && (panel != AppPanel.Monitors || !areShown)) show(panel, areShown)

  /** whether there is something to click */
  def isOpen: Boolean = showsPanels || showsGraph

  def showsGraph: Boolean = shows(AppPanel.Graph)

  def showsGraph_=(isShown: Boolean): Unit = show(AppPanel.Graph, isShown)

  /** between `nextFrame` and `draw` */
  def draw(): Unit = {
    if (app.input.wasPressed(panelsKey)) showsPanels = !showsPanels
    if (app.input.wasPressed(graphKey)) showsGraph = !showsGraph
    val isAlt = app.input.isDown(GLFW_KEY_LEFT_ALT) || app.input.isDown(GLFW_KEY_RIGHT_ALT)
    if (app.input.wasPressed(GLFW_KEY_F11) || (isAlt && app.input.wasPressed(GLFW_KEY_ENTER))) turnFullScreen()
    if (app.input.wasPressed(GLFW_KEY_F12) && app.frameNumber > 1) { val _ = savePicture() }
    if (asked != null) printGraph()
    if (isOpen) followWhite()
    if (!shows(AppPanel.Scene)) scene.close()
    panel(AppPanel.Times)(times.draw())
    panel(AppPanel.Memory)(memory.draw())
    panel(AppPanel.Image)(image.draw())
    panel(AppPanel.Settings)(settings.draw())
    panel(AppPanel.Scene)(scene.draw())
    panel(AppPanel.Smoke)(smoke.nn.draw())
    panel(AppPanel.Sky)(sky.nn.draw())
    panel(AppPanel.Monitors)(monitors.draw())
    panel(AppPanel.Graph)(graph.draw())
  }

  /** of the first window; without one nothing */
  def isFullScreen: Boolean = app.monitors.spread != WindowSpread.Window

  /** as F11: [[AppMonitors.turn]] */
  def turnFullScreen(): Unit = app.monitors.turn()

  /** As F12: what was drawn last, not before the second frame.
   *
   * @return the file */
  def savePicture(): Path = {
    val file = pictures.resolve(s"${app.title}-${HeadlessRun.pictureName(app.frameNumber - 1)}")
    app.savePng(file)
    println(s"${file.toAbsolutePath}\n${app.report}")
    forgetGraph()
    asked = new ObservedFrame(app.frames.history)
    file
  }

  /** before the panels are drawn */
  def record(list: VulkanCommandList): Unit = image.record(list)

  override def close(): Unit = {
    forgetGraph()
    scene.close()
    graph.close()
    image.close()
  }

  /** Images are as bright as the picture is now, for by night the light of noon would be the white of black ones; a range that was dragged stays. */
  private def followWhite(): Unit = {
    val now = 1.0 / app.exposure
    if (image.luminanceRange.to == white) image.luminanceRange.set(0.0, now)
    if (graph.viewer.luminanceRange.to == white) graph.viewer.luminanceRange.set(0.0, now)
    white = now.toFloat
  }

  /** null if none of its class is in the environment of the app */
  private def panelOf[E <: Environment, P](make: E => P)(using ClassTag[E]): P | Null = {
    val found = app.environments.find[E]
    if (found == null) null else make(found)
  }

  private def isThere(panel: AppPanel): Boolean = panel match {
    case AppPanel.Scene => app.isSceneDrawn
    case AppPanel.Smoke => smoke != null
    case AppPanel.Sky => sky != null
    case _ => true
  }

  private inline def panel(which: AppPanel)(inline body: Unit): Unit = if (shows(which)) {
    val letter = ImGui.getFontSize.toFloat
    // under a main menu bar of the program
    val free = ImGui.getMainViewport
    val (screenWide, screenHigh, top) = (Math.min(free.getWorkSizeX, app.monitors.panelArea.width.toFloat), free.getWorkSizeY, free.getWorkPosY)
    val (unitX, unitY) = (Math.min(letter, screenWide / 122f), Math.min(letter, screenHigh / 61f))
    val (wide, high) = if (which.width > 0) (which.width * unitX, which.height * unitY) else (screenWide - 2f * unitX, screenHigh - 2f * unitY)
    places(which.ordinal).next(which.x * unitX, top + which.y * unitY, wide, high)
    if (ImGui.begin(which.title, open(which.ordinal))) body
    ImGui.end()
  }

  private def scaleOf(image: VulkanImage): Double =
    if ((image eq app.picture.color) || (image eq app.picture.resolved)) app.picture.scale else 0.0

  private def printGraph(): Unit = {
    val frame = asked.nn.ready
    if (frame != null) {
      println(FrameGraph.of(frame).text)
      forgetGraph()
    }
  }

  private def forgetGraph(): Unit = {
    val before = asked
    asked = null
    if (before != null) before.close()
  }
}


object AppInspector {
  /** where there may be none too */
  given CanEqual[AppInspector | Null, AppInspector | Null] = CanEqual.derived
}
