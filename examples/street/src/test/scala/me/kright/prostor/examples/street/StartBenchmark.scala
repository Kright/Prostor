package me.kright.prostor.examples.street

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.sky.Clouds

import java.lang.management.ManagementFactory
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** The first 15 seconds, or more till all is there, of a street with a car in a window: when each thing is there, in seconds from the start of the process, and how long the turns of the
 * loop take meanwhile. A driver that has seen the shaders gives other numbers: `__GL_SHADER_DISK_CACHE_PATH=<empty folder>`, `MESA_SHADER_CACHE_DIR`. On a display
 * nobody sees: `tools/hidden-display`. Arguments: `rays`, `clouds`, both or none. */
object StartBenchmark {
  private val seconds = 15.0

  def main(args: Array[String]): Unit = {
    val startedMs = ManagementFactory.getRuntimeMXBean.nn.getStartTime

    def now: Double = (System.currentTimeMillis() - startedMs) / 1e3

    Using.resource(new ProstorApp("Start", 1280, 800, environment = Vienna.sky(17, if (args.contains("clouds")) Clouds() else null), hasRays = args.contains("rays"), cache = null,
      startWith = _.nearest(AppSettings(vsync = false, rateLimit = 120)))) { app =>
      val street = buildStreet(app, 120)
      val car = app.build("car")(CarModel())
      val camera = new FlyingCamera(Pga3dPoint(3, 1.7, -8))
      camera.lookAt(Pga3dPoint(0, 1, 0))
      val turns = ArrayBuffer[(at: Double, ms: Double)]()
      var picture, world, carThere, streetThere = 0.0
      var last = System.nanoTime()
      while (picture == 0 || now < picture + seconds || (streetThere == 0 && now < 90)) {
        app.nextFrame()
        app.draw(app.look(camera.pose))
        val ended = System.nanoTime()
        if (picture == 0) picture = now else turns += ((now, (ended - last) / 1e6))
        last = ended
        if (world == 0 && app.isWorldReady) world = now
        if (carThere == 0 && car.isLoaded) carThere = now
        if (streetThere == 0 && !app.loading.isGoingOn) streetThere = now
      }
      val there = Math.max(carThere, streetThere)

      def told(name: String, some: Iterable[(at: Double, ms: Double)]): String = {
        val sorted = some.toSeq.sortBy(-_.ms)
        if (sorted.isEmpty) s"no turns $name" else f"${sorted.size} turns $name, ms: ${sorted(sorted.size / 2).ms}%.0f, over 20 ${sorted.count(_.ms > 20)}, the longest " +
          sorted.take(4).map(turn => f"${turn.ms}%.0f at ${turn.at}%.1f").mkString(", ")
      }

      val (before, after) = turns.partition(_.at <= there)
      println(f"picture $picture%.2f world $world%.2f car $carThere%.2f all $there%.2f s; ${told("till then", before)}; ${told("after", after)}")
    }
  }
}
