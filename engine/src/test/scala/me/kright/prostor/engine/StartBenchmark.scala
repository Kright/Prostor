package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.engine.panel.LoadingPanel
import me.kright.prostor.view.{DisplayArea, Displays, EnvironmentStack, HdrPicture}
import me.kright.prostor.glfw.{Glfw, GlfwWindow}
import me.kright.prostor.model.*
import me.kright.prostor.natives.LwjglNatives
import me.kright.prostor.tone.{DisplayCanvas, PlainTone}
import me.kright.prostor.scene.{LodByError, Scene}
import me.kright.prostor.glsl.{ReplacingCompiler, ShadercCompiler}
import me.kright.prostor.sky.{Almanac, EarthSky}
import me.kright.prostor.vulkan.*
import org.lwjgl.system.Library

import java.lang.management.ManagementFactory
import java.time.Instant
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** What the start of a program is made of, 1280×800, ms. Pipelines are compiled only with the caches of the driver off: `__GL_SHADER_DISK_CACHE=0`,
 * `MESA_SHADER_CACHE_DISABLE=true`. Arguments: a part of the name of a device; `parts`, made by hand in the order of [[ProstorApp]], or `app`; `window` or `none`. */
object StartBenchmark {
  private val parts = ArrayBuffer[String]()
  private var lastNs = 0L
  private var beganNs = 0L

  def main(args: Array[String]): Unit = {
    parts += s"JVM ${ManagementFactory.getRuntimeMXBean.nn.getUptime}"
    beganNs = System.nanoTime()
    lastNs = beganNs
    if (args(1) == "parts") byHand(args(0), hasWindow = args(2) == "window") else byApp(args(0), hasWindow = args(2) == "window")
    println(parts.mkString("start: ", ", ", ""))
  }

  private def part[T](name: String)(body: => T): T = {
    val made = body
    val now = System.nanoTime()
    parts += f"$name ${(now - lastNs) / 1e6}%.0f"
    lastNs = now
    made
  }

  private def sky: EarthSky = new EarthSky(Almanac(latitude = 0.97, longitude = 0.66).at(Instant.parse("2026-06-21T15:00:00Z").nn))

  private def byHand(card: String, hasWindow: Boolean): Unit = Using.resource(new CloseableScope) { scope =>
    part("natives")(LwjglNatives.load("lwjgl", classOf[Library]))
    val glfw = if (hasWindow) part("GLFW")(scope.addOrCloseScope(new Glfw)) else null
    val window = if (glfw == null) null else part("window")(scope.addOrCloseScope(new GlfwWindow(glfw, "start", 1280, 800)))
    val instance = part("instance")(scope.addOrCloseScope(new VulkanInstance("start", VulkanValidation.Off, if (glfw == null) ArraySeq.empty else glfw.surfaceExtensions)))
    val features = if (glfw == null) Set.empty[VulkanFeature] else Set(VulkanFeature.Swapchain)
    given device: VulkanDevice = part("device")(scope.addOrCloseScope(new VulkanDevice(instance, VulkanNeeds(features = VulkanNeeds().features ++ features),
      instance.devices.find(_.name.contains(card)).orNull)))
    val surface = if (window == null) null else part("surface")(scope.addOrCloseScope(new VulkanWindowSurface("start", window)))
    val glsl = part("shaderc")(new ReplacingCompiler(scope.addOrCloseScope(new ShadercCompiler), ArraySeq.empty))
    val frames = part("frames")(scope.addOrCloseScope(new VulkanFrames))
    if (surface != null) part("a window of one colour") {
      surface.acquire()
      val image = scope(new VulkanImage(VulkanImageInfo("start/clear", VulkanFormat.Rgba8, 1280, 800, target = true)))
      frames.frame { list =>
        list.render(new VulkanRenderPass("clear", ArraySeq(VulkanAttachment(image.whole, VulkanLoad.Clear(0.1f, 0.1f, 0.1f, 1f)))))(_ => ())
        list.show(image.whole, surface)
      }
    }
    val panels = part("panels")(scope.addOrCloseScope(new WindowPanels(glsl, window)))
    val tone = part("tone")(scope.addOrCloseScope(new PlainTone(glsl)))
    val canvas = part("canvas")(scope.addOrCloseScope(new DisplayCanvas("main", tone, DisplayArea.row(ArraySeq((1280, 800))))))
    val environment = sky
    val environments = scope(new EnvironmentStack(environment))
    part("sky")(environments.open(glsl))
    part("panels and the tone drawn") {
      panels.begin(1280, 800, 0.01)
      panels.end()
      val viewpoint = canvas.withBorder(Displays.single(1.0, 1.6).viewpoint(Pga3dMotor.id, canvas.areas))
      frames.frame { list =>
        canvas.begin(list)
        canvas.finish(list, viewpoint)
        panels.draw(list, canvas.shown(0))
      }
      device.queue.flush().await()
    }
    part("scene")(scope.addOrCloseScope(new Scene(glsl, environment, HdrPicture.formats(), new LodByError(pixels = 1, band = 0.01))))
  }

  private def byApp(card: String, hasWindow: Boolean): Unit = {
    val run = if (hasWindow) null else new HeadlessRun(100, loadsAtOnce = false)
    Using.resource(part("app")(new ProstorApp("start", 1280, 800, run, panels = true, environment = sky, card = _.devices.find(_.name.contains(card)).orNull))) { app =>
      val eye = part("eye")(new AppEye(app))
      val panel = new LoadingPanel(app)
      val box = part("build")(app.build("box")(Model(SolidMesh.box("box", Pga3dAABB(Pga3dPoint(-1, -1, 5), Pga3dPoint(1, 1, 7))), Material("box"))))

      def turn(): Unit = {
        app.nextFrame()
        eye.follow()
        panel.draw(isAlone = !app.isWorldReady)
        app.draw(app.look(Pga3dMotor.id))
      }

      part("the first picture")(turn())
      println(s"from main to it: ${(System.nanoTime() - beganNs) / 1_000_000} ms")
      while (!app.isWorldReady) turn()
      part("the world")(())
      while (!box.isLoaded) turn()
      part("the model")(())
      for (_ <- 0 until 100) turn()
      if (app.watch != null) println(f"the longest time without an answer: ${app.watch.longest * 1e3}%.0f ms")
    }
  }
}
