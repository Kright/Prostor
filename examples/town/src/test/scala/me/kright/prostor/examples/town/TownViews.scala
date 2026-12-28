package me.kright.prostor.examples.town

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.model.Placement
import me.kright.prostor.sky.{EarthSky, SkyClock}

import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Pictures of the town alone: `townViews 1920 1080 13 folder 0,1.4,0,0,0`, metres of the eye, and degrees to the right and up. */
@main def townViews(width: Int, height: Int, hour: Double, folder: String, eyes: String*): Unit = {
  val started = System.nanoTime()
  val sky = new EarthSky(new SkyClock(latitude = 0.841, dayOfYear = 172, solarHour = hour - 0.94, pace = 0))
  Using.resource(new ProstorApp("Town", width, height, new HeadlessRun(Int.MaxValue), environment = sky, types = Town.types)) { app =>
    val lights = Town.build(app)
    println(f"built after ${(System.nanoTime() - started) / 1e9}%.1f s")
    app.nextFrame()
    println(f"${(System.nanoTime() - started) / 1e9}%.1f s to the first frame")
    app.draw(app.look(Placement.id.pose))
    val eye = new AppEye(app)
    for (view <- eyes) {
      val Array(x, y, z, yaw, pitch) = view.split(',').map(_.toDouble)
      eye.jump()
      val times = for (_ <- 0 until 90) yield {
        app.nextFrame()
        eye.follow()
        lights.show(sky.clock.nn.solarHour)
        app.draw(app.look(Placement.at(x, y, z, Math.toRadians(yaw), pitch = Math.toRadians(pitch)).pose))
        Option(app.frames.history.completed).fold(0.0)(_.gpuNs / 1e6)
      }
      app.savePng(Path.of(folder, s"$hour-$view.png"))
      println(f"$hour $view: ${times.drop(40).sorted.apply(25)}%.2f ms")
    }
    println(app.counts)
  }
}
