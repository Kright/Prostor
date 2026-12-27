package me.kright.prostor.examples.street

import com.sun.management.OperatingSystemMXBean
import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.engine.panel.LoadingPanel
import me.kright.prostor.model.{MaterialState, Placement}
import me.kright.prostor.scene.ShaderCompiling
import me.kright.prostor.vulkan.VulkanNeeds

import java.lang.management.ManagementFactory
import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** The first start of a game with seven types of materials of its own, the street with lamps and shadows at dusk, a car whose paint and glass send rays, mirrors, panels and the glare of an eye:
 * when each thing is there, in seconds from the start of the process, and the seconds of the processor till then. The driver has seen nothing with an empty folder in
 * `__GL_SHADER_DISK_CACHE_PATH`, or `MESA_SHADER_CACHE_DIR`. On a display nobody sees: `tools/hidden-display`. Arguments: `rays` for reflections by rays, `norays` for an app that has them and
 * a setting that does not, `turn` for one that turns them the other way when all is there and then makes glass of the paint, `beforehand` for all shaders with the models,
 * `pipelines=<folder>` for a `VkPipelineCache` there, `picture=<file>`. */
object FirstStartBenchmark {
  def main(args: Array[String]): Unit = {
    val startedMs = ManagementFactory.getRuntimeMXBean.nn.getStartTime
    val system = ManagementFactory.getOperatingSystemMXBean.asInstanceOf[OperatingSystemMXBean]

    def now: Double = (System.currentTimeMillis() - startedMs) / 1e3

    def told(name: String): String = f"$name $now%.2f s (${system.getProcessCpuTime / 1e9}%.1f of the processor)"

    val hasRays = args.contains("rays") || args.contains("norays")
    val from = AppSettings(vsync = false, rateLimit = 120)
    val settings = if (args.contains("norays")) from.copy(rays = from.rays.copy(perPixel = 0)) else from
    def fileOf(name: String): Option[Path] = args.find(_.startsWith(s"$name=")).map(asked => Path.of(asked.drop(name.length + 1)))

    val compiling = if (args.contains("beforehand")) ShaderCompiling.Beforehand else ShaderCompiling.WhenNeeded
    Using.resource(new ProstorApp("First start", 1280, 800, panels = true, environment = Vienna.sky(20.5), hasRays = hasRays, types = FirstStartTypes.all, startWith = _.nearest(settings),
      compiling = compiling, needs = VulkanNeeds(pipelineFolder = fileOf("pipelines").orNull))) { app =>
      val lanterns = Street.lamps(app.lights, buildStreet(app, 120))
      lanterns.factor = 1
      val car = app.build("car")(CarModel())
      new CarLamps(app.lights, car).show(isDark = true, isBraking = false)
      val things = for ((own, i) <- FirstStartTypes.all.zipWithIndex) yield app.build(own.name, FlatArray.from(ArraySeq(Placement.at(2.5 * (i - 3), 0.3, 4))))(FirstStartTypes.model(own))
      val camera = new FlyingCamera(Pga3dPoint(1, 2.5, -6))
      camera.lookAt(Pga3dPoint(0, 0.8, 3))
      val eye = new AppEye(app)
      val loading = new LoadingPanel(app)
      val lines = ArrayBuffer[String]()
      val turns = ArrayBuffer[Double]()

      def turn(): Unit = {
        val begun = System.nanoTime()
        app.nextFrame()
        eye.follow()
        loading.draw(isAlone = false)
        app.draw(app.look(camera.pose))
        turns += (System.nanoTime() - begun) / 1e6
      }

      def turnsUntil(name: String, atMost: Double = 180)(isThere: => Boolean): Unit = {
        val end = now + atMost
        turns.clear()
        while ({ turn(); !isThere && now < end }) ()
        lines += f"${told(name)}, ${turns.size} turns, the longest ${turns.max}%.0f ms"
      }

      turnsUntil("picture")(true)
      turnsUntil("world")(app.isWorldReady)
      turnsUntil("all")(!app.loading.isGoingOn)
      turnsUntil("two seconds later", 2)(false)
      fileOf("picture").foreach(app.savePng(_))
      if (args.contains("turn")) {
        val rays = app.settings.rays
        app.settings = app.settings.copy(rays = rays.copy(perPixel = 1 - rays.perPixel))
        turnsUntil("the other rays")(!app.isChanging)
        val paint = things(FirstStartTypes.all.indexOf(FirstStartTypes.paint)).model.nn.materials(0)
        app.scene.change(paint, paint.value.copy(state = MaterialState.Blended, opacity = 0.5))
        turnsUntil("glass of paint")(true)
        lines += s"${app.scene.shaderHalt}"
      }
      lines.foreach(println)
    }
  }
}
