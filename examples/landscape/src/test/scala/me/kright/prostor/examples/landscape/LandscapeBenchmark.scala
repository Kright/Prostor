package me.kright.prostor.examples.landscape

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.nature.*
import me.kright.prostor.sky.*

import scala.collection.mutable
import scala.util.Using

/** Where the time of the card goes on a stand of `landscape`, as it is and `plain`, by a sun that moves as in life: the mean of 240 frames, 95 of 100, and the dearest passes. One frame is no measure: maps of the sun
 * and clouds are drawn by pieces, in some frames and not in others. Metres, degrees, metres a second ahead; scales of the picture for `plain`. */
@main def landscapeBenchmark(x: Double, z: Double, up: Double, yaw: Double, pitch: Double, speed: Double, scales: Double*): Unit = {
  for (scale <- 0.0 +: scales) {
    val isPlain = scale > 0
    val sky = new EarthSky(new SkyClock(latitude = 0.8, dayOfYear = 232, solarHour = 10), Planet.earth.hazy(45_000, scaleHeight = 700), Clouds(cover = 0.25), if (isPlain) CloudsDetail.light else CloudsDetail())
    Using.resource(new ProstorApp("Landscape", 1280, 800, new HeadlessRun(Int.MaxValue), environment = sky, types = Nature.types, startWith = _.nearest(if (isPlain) AppQuality.Light.of(AppSettings()).copy(scale = scale) else AppSettings()))) { app =>
      val land = Island.land
      val camera = new FlyingCamera(Pga3dPoint(x, land.surface(x, z) + up, z), yaw = Math.toRadians(yaw), pitch = Math.toRadians(pitch))
      val eye = new AppEye(app)
      val nature = new Nature(app, land, if (isPlain) NatureLook.plain else NatureLook())

      def turn(speed: Double): Unit = {
        app.nextFrame()
        eye.follow()
        sky.advance(app.dt)
        val to = camera.position + camera.pose.axisZ * (speed * app.dt)
        camera.position = Pga3dPoint(to.x, land.surface(to.x, to.z) + up, to.z)
        val view = app.look(camera.pose)
        nature.follow(view)
        app.draw(view)
      }

      while (!nature.isReady) turn(speed = 0)
      for (_ <- 0 until 90) turn(speed)
      val times = new Array[Double](240)
      val passes = mutable.HashMap.empty[String, Double]
      for (i <- times.indices) {
        turn(speed)
        val frame = app.frames.history.completed.nn
        times(i) = frame.gpuNs * 1e-6
        val record = frame.record
        for (row <- 0 until record.rowCount if record.parentOf(row) < 0) {
          val pass = record.labelOf(row).replaceAll("[0-9]+", "").trim
          passes(pass) = passes.getOrElse(pass, 0.0) + record.gpuNsOf(row) * 1e-6 / times.length
        }
      }
      val dearest = passes.toSeq.sortBy(-_._2).take(8).map((name, ms) => f"$name $ms%.2f").mkString(", ")
      println(f"${if (isPlain) s"plain, scale $scale" else "as it is"}: mean ${times.sum / times.length}%.2f ms, 95 of 100 within ${times.sorted.apply(times.length * 95 / 100)}%.2f; $dearest")
    }
  }
}
