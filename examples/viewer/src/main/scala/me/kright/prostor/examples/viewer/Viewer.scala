package me.kright.prostor.examples.viewer

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.{OrbitAxes, OrbitCamera, OrbitView}
import me.kright.prostor.view.Displays
import me.kright.prostor.remote.RemoteServer
import me.kright.prostor.scene.{SceneHit, SceneNode}
import me.kright.prostor.sky.{EarthSky, Heavens}
import org.lwjgl.glfw.GLFW.*

import java.nio.file.Path
import java.util.Locale
import scala.util.Using

/** A model from a file on one to three displays, `lantern.glb 3 --headless 60 --png lantern.png`. The camera is that of Blender, an [[OrbitCamera]]: the middle button and the wheel, the numpad, Home.
 * The balls at the top right go to the sides. The right button of the mouse and the arrows turn the sun; a click names what is under the mouse, and `.` of the numpad goes to it. With `--laptop` Alt and the left button are the
 * middle one, and digits are the numpad. G is a grid of metres at the height of zero. With `--remote` an agent may ask what is drawn and why. */
@main def viewer(file: String, options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val displays = own.flatMap(_.toIntOption).headOption.getOrElse(1)
  val sky = new EarthSky(Heavens.over(latitude = 0.8, dayOfYear = 172, solarHour = 9))
  Using.resource(new ProstorApp("Viewer", 1280, 720, run, inspector = true, environment = sky, hasRays = true,
    startWith = limits => limits.withRaysIfDiscrete(AppSettings()))) { app =>
    val remote = if (!own.contains("--remote")) null else
      app.scope(new RemoteServer(app, about = s"the model $file under a sky, without a ground; the user moves the camera and the sun"))
    playViewer(app, sky, Path.of(file), displays, isLaptop = own.contains("--laptop"), remote = remote)
  }
}

def playViewer(app: ProstorApp, sky: EarthSky, file: Path, displayCount: Int, isLaptop: Boolean = false, remote: RemoteServer | Null = null): Unit = {
  val fovY = 0.6
  val shown = app.load(file)
  var chosen: SceneNode | Null = null
  val camera = new OrbitCamera(OrbitView.looking(from = Pga3dPoint(1.4, 0.8, 4), to = Pga3dPoint(0, 0, 0)))
  camera.fovY = fovY
  camera.all = () => shown.root.box()
  camera.chosen = () => if (chosen == null) camera.all() else chosen.nn.box()
  camera.emulatesMiddleButton = isLaptop
  camera.emulatesNumpad = isLaptop
  val axes = new OrbitAxes(app, camera)
  val hasPanels = app.inspecting != null
  var isFound = false
  val eye = new AppEye(app)
  var sunYaw = 0.6
  var sunHeight = 0.6
  var named = ""

  while (app.nextFrame()) {
    val model = shown.model
    if (model != null && !isFound) {
      camera.view = camera.view.around(model.model.box, fovY)
      camera.flying.speed = camera.view.distance / 4
      isFound = true
      shown.notes.foreach(println)
    }

    val input = app.input
    camera.follow(input, app.dt, app.height)
    if (hasPanels) axes.follow()
    if (!camera.isFlying && input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_RIGHT)) {
      input.capturesMouse = true
      sunYaw += input.dx * 0.005
      sunHeight -= input.dy * 0.005
    }
    if (input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_LEFT)) {
      val hits = app.pick(input.x, input.y)
      chosen = if (hits.isEmpty) null else hits(0).node
      named = if (hits.isEmpty) "" else nameOf(hits(0), camera.view.eye)
    }
    if (named.nonEmpty) app.text.line(named, y = 0.05, size = 0.03)
    if (input.wasPressed(GLFW_KEY_G)) app.floorGrid.isShown = !app.floorGrid.isShown
    sunYaw += app.dt * input.axis(GLFW_KEY_RIGHT, GLFW_KEY_LEFT)
    sunHeight += app.dt * input.axis(GLFW_KEY_UP, GLFW_KEY_DOWN)
    sunHeight = Math.clamp(sunHeight, -0.2, 1.5)
    sky.heavens = Heavens(sun = Pga3dVector(Math.sin(sunYaw) * Math.cos(sunHeight), Math.sin(sunHeight), Math.cos(sunYaw) * Math.cos(sunHeight)))

    if (hasPanels) axes.draw()

    // monitors in an arc, a pixel of each as wide as high
    val width = app.width.toDouble / displayCount
    val distance = app.height / 2 / Math.tan(fovY / 2)
    val displays = Displays.row(displayCount, width, app.height, distance, turn = 2 * Math.atan(width / 2 / distance))
    eye.follow()
    app.draw(app.look(camera, displays.copy(near = camera.near)))
    if (remote != null) remote.answer()
  }
}

private def nameOf(hit: SceneHit, eye: Pga3dPoint): String =
  s"${hit.node}, '${hit.part.material.value.name}', ${String.format(Locale.ROOT, "%.2f", (hit.place - eye).norm)} m"
