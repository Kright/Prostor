package me.kright.prostor.editor

import imgui.ImGui
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.engine.camera.OrbitView
import me.kright.prostor.sky.EarthSky
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.system.MemoryStack
import org.scalatest.Assertions.assume

import java.io.IOException
import java.lang.ProcessBuilder.Redirect
import java.nio.file.{Files, Path}
import java.util.concurrent.TimeUnit
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** An editor of a scene in a window of 800 × 600, to which another process comes by the mouse of the display. */
final class EditorWindow(app: ProstorApp, file: Path) {
  assume(glfwGetPlatform() == GLFW_PLATFORM_X11, "the mouse of another process is of X11")
  private val changes = ArrayBuffer[String]()
  private var lastNoted = ""
  private val window = app.window.nn
  glfwSetWindowSize(window.handle, 800, 600)
  glfwSetWindowPos(window.handle, 300, 200)
  val editor: Editor = new Editor(app, app.environment.asInstanceOf[EarthSky], EditorOptions(file, Files.createTempDirectory("prostor-models"), isLaptop = false), new RecentFiles(null))

  turnUntil(app.width == 800 && app.frameNumber > 20 && !app.loading.isGoingOn)
  // the middle of the world is to the left of the panel
  editor.camera.orbit.view = OrbitView.looking(from = Pga3dPoint(1.5, 8, 14), to = Pga3dPoint(1.5, 0, 0))
  private val last = app.frameNumber + 3
  turnUntil(app.frameNumber >= last)

  def turnUntil(isDone: => Boolean): Unit = {
    val until = System.nanoTime() + 120_000_000_000L
    while (!isDone) {
      if (System.nanoTime() > until || !app.nextFrame()) throw new IllegalStateException(s"it takes too long: $story")
      editor.turn()
      note()
    }
  }

  /** and the panel has been drawn by it */
  def resize(width: Int, height: Int): Unit = {
    glfwSetWindowSize(window.handle, width, height)
    turnUntil(app.width == width && app.height == height)
    val last = app.frameNumber + 2
    turnUntil(app.frameNumber >= last)
  }

  /** as the system shows it */
  def titleSeen: String = glfwGetWindowTitle(window.handle).nn

  /** a line for each turn in which something was another than in the one before: what to read when a test fails */
  def story: String = changes.mkString("\n", "\n", "\n")

  private def note(): Unit = {
    val input = app.input
    val now = s"mouse ${input.x.round},${input.y.round} of ${app.width}, the panel ${editor.axes.right.round} wide${if (ImGui.getIO.getWantCaptureMouse) ", over a panel" else ""}${if (input.isFocused) "" else ", no focus"}, down ${input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_LEFT)}, " +
      s"menu ${editor.bar.isOpen} ${editor.bar.under}, files ${editor.files.isOpen} ${editor.files.complaint}, question ${editor.menu.isOpen} of ${editor.menu.offered.size}, typed ${app.input.typed.size}, chosen ${desk.chosen.names.mkString(" ")}, busy ${desk.isBusy}, held ${input.capturesMouse}, step ${desk.scene.lastStep}"
    if (now != lastNoted) changes += f"turn ${app.frameNumber}, ${app.time}%.2f s: $now"
    lastNoted = now
  }

  def desk: SceneDesk = editor.desk.asInstanceOf[SceneDesk]

  /** `x,y` of the display for a pixel of the window */
  def onScreen(x: Double, y: Double): String = Using.resource(MemoryStack.stackPush()) { stack =>
    val (left, top) = (stack.mallocInt(1), stack.mallocInt(1))
    glfwGetWindowPos(window.handle, left, top)
    s"${Math.round(left.get(0) + x)},${Math.round(top.get(0) + y)}"
  }

  def onScreen(point: Pga3dPoint): String = {
    val place = app.onDisplay(editor.camera.viewpoint, point).nn
    onScreen(place.x * app.width, place.y * app.height)
  }

  private def tellTurn(process: Process): Unit = {
    try {
      process.getOutputStream.nn.write(1)
      process.getOutputStream.nn.flush()
    } catch {
      case _: IOException => // it has just ended
    }
  }

  /** Turns go on while the process is at it, and then until something is so.
   *
   * @param main an object of this package */
  def beside(main: String, arguments: Seq[String])(until: => Boolean): Unit = {
    val command = Seq(Path.of(System.getProperty("java.home"), "bin", "java").toString, "-cp", System.getProperty("java.class.path").nn, s"me.kright.prostor.editor.$main") ++ arguments
    val process = new ProcessBuilder(command*).redirectOutput(Redirect.INHERIT).redirectError(Redirect.INHERIT).start()
    try {
      turnUntil {
        if (process.isAlive) tellTurn(process)
        until && !process.isAlive
      }
      if (process.exitValue != 0) throw new IllegalStateException(s"$main: ${process.exitValue}")
    } finally {
      process.destroyForcibly()
      process.waitFor(10, TimeUnit.SECONDS)
    }
  }
}
