package me.kright.prostor.editor

import imgui.ImGui
import imgui.flag.ImGuiKey
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.OrbitView
import me.kright.prostor.importer.ModelReader
import me.kright.prostor.view.{DisplayPlace, Radiance}
import me.kright.prostor.vulkan.{VulkanInstance, VulkanPhysicalDevice, VulkanValidation}
import org.lwjgl.glfw.GLFW.*

import java.awt.image.BufferedImage
import java.nio.file.{Files, Path}
import java.util.concurrent.Executor
import javax.imageio.ImageIO
import scala.collection.immutable.ArraySeq

/** Who sits before an editor without a window: presses, moves and looks at the picture. llvmpipe takes 60 ms for one, ten times all else of a turn: there it is drawn when it is looked at, and in
 * each 16th turn, so that this card too draws what a test goes through.
 *
 * @param copier finds and copies files at once, so that a test need not wait */
final class EditorHand(card: VulkanInstance => VulkanPhysicalDevice, options: EditorOptions, width: Int = 960, height: Int = 540, port: Int = 0,
                       recent: RecentFiles = new RecentFiles(null), copier: Executor = _.run(),
                       readers: ArraySeq[ModelReader] = ArraySeq.empty) extends AutoCloseable {
  private var keys = Set[Int]()
  private var buttons = Set[Int]()
  private var typed = ""
  private var wheel = 0.0
  private var isWatched = false
  var x, y = 0.0
  /** let go over the window in the next turn */
  var dropped = ArraySeq.empty[String]
  private val sky = ModelLight.newSky
  val app: ProstorApp = new ProstorApp("editor", width, height, new HeadlessRun(Int.MaxValue, script = (_, input) => write(input), draws = isDrawn), inspector = true, environment = sky,
    validation = VulkanValidation.Core, card = card, cache = null, readers = readers)
  val editor: Editor = new Editor(app, sky, options, recent, port, copier)

  def turn(times: Int = 1): Unit = for (_ <- 0 until times) turnWith(())

  /** `events` come to ImGui, which has no other ones here, before the editor's own turn */
  def turnWith(events: => Unit): Unit = {
    if (!app.nextFrame()) throw new IllegalStateException("the run is over")
    events
    editor.turn()
  }

  /** down for a turn, then up for one */
  def press(chord: KeyChord): Unit = {
    val modifiers = Set(GLFW_KEY_LEFT_CONTROL -> chord.isCtrl, GLFW_KEY_LEFT_SHIFT -> chord.isShift, GLFW_KEY_LEFT_ALT -> chord.isAlt).collect { case (key, true) => key }
    holding(modifiers.toSeq*) {
      keys += chord.key
      turn()
      keys -= chord.key
      turn()
    }
  }

  def press(key: Int): Unit = press(KeyChord(key))

  /** the camera at once there, and a turn */
  def look(from: Pga3dPoint, to: Pga3dPoint): Unit = {
    editor.camera.orbit.view = OrbitView.looking(from, to)
    turn(2)
  }

  /** the mouse over a point of the world */
  def aim(point: Pga3dPoint): Unit = {
    val place = app.onDisplay(editor.camera.viewpoint, point).nn
    x = place.x * app.width
    y = place.y * app.height
  }

  def click(point: Pga3dPoint): Unit = {
    aim(point)
    turn()
    click()
  }

  def holding(held: Int*)(body: => Unit): Unit = {
    keys ++= held
    body
    keys --= held
  }

  def write(text: String): Unit = {
    typed = text
    turn()
  }

  def click(button: Int = GLFW_MOUSE_BUTTON_LEFT): Unit = dragging(button)(turn())

  def dragging(button: Int)(body: => Unit): Unit = {
    buttons += button
    body
    buttons -= button
    turn()
  }

  def roll(steps: Double): Unit = {
    wheel = steps
    turn()
  }

  /** for ImGui, down for a turn and up for one
   *
   * @param key by `ImGuiKey.…` */
  def pressInPanel(key: Int, isCtrl: Boolean = false): Unit = {
    turnWith(if (isCtrl) ImGui.getIO.addKeyEvent(ImGuiKey.ImGuiMod_Ctrl, true))
    for (isDown <- Seq(true, false)) turnWith(ImGui.getIO.addKeyEvent(key, isDown))
    turnWith(if (isCtrl) ImGui.getIO.addKeyEvent(ImGuiKey.ImGuiMod_Ctrl, false))
  }

  /** for the field of ImGui that has the keys */
  def writeInPanel(text: String): Unit = {
    turnWith(ImGui.getIO.addInputCharactersUTF8(text))
    turn(2)
  }

  /** out of a menu that is open, by a part of its name */
  def choose(name: String): Unit = {
    write(name)
    press(GLFW_KEY_ENTER)
  }

  /** Each turn has its picture from here on: for who asks how the light or an eye that gets used to it goes on, or for the memory that frames take. */
  def watch(): Unit = isWatched = true

  /** @param place of `onDisplay` */
  def light(place: DisplayPlace): Radiance = {
    lookUp()
    app.pixel((place.x * app.width).toInt, (place.y * app.height).toInt).radiance
  }

  /** with the panels, into `target/pictures`, for people */
  def save(name: String): Unit = {
    lookUp()
    app.savePng(Files.createDirectories(Path.of("target", "pictures")).resolve(s"$name.png"))
  }

  def picture: ArraySeq[Byte] = ofPng(file => ArraySeq.unsafeWrapArray(Files.readAllBytes(file)))

  /** with the panels, as it is seen */
  def shown: BufferedImage = ofPng(file => ImageIO.read(file.toFile).nn)

  override def close(): Unit = app.close()

  /** one turn more, if the last had no picture */
  private def lookUp(): Unit = if (!app.isDrawing) {
    isWatched = true
    turn()
    isWatched = false
  }

  private def isDrawn(number: Long): Boolean = isWatched || number % 16 == 0 || !app.device.physical.driver.startsWith("llvmpipe")

  private def ofPng[T](read: Path => T): T = {
    lookUp()
    val file = Files.createTempFile("prostor-editor", ".png")
    try {
      app.savePng(file)
      read(file)
    } finally Files.delete(file)
  }

  private def write(input: FrameInput): Unit = {
    for (key <- 0 until input.keys.count) input.keys.set(key, keys.contains(key))
    for (button <- 0 until input.mouseButtons.count) input.mouseButtons.set(button, buttons.contains(button))
    input.dx = x - input.x
    input.dy = y - input.y
    input.x = x
    input.y = y
    input.wheel = wheel
    input.typed = typed
    input.dropped = dropped
    typed = ""
    dropped = ArraySeq.empty
    wheel = 0
  }
}
