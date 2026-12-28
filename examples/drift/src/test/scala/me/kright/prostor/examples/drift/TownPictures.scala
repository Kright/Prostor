package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.examples.street.Vienna
import me.kright.prostor.examples.town.Town
import me.kright.prostor.model.Placement
import me.kright.prostor.smoke.Smoke
import org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE

import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** A car stands at a place of [[Town]]: a picture of it, and the median time of a frame on the GPU. `x`, `z` and `yaw`, degrees to the right, are of the car; a word is a [[DriftView]].
 * `townPictures 1920 1080 21.6 pictures 0,0,0,seat 0,100,90,behind`; `norays` for a card that is weak */
@main def townPictures(width: Int, height: Int, hour: Double, folder: String, places: String*): Unit = {
  for (place <- places if place != "norays") {
    val Array(x, z, yaw, view) = place.split(',')
    val from = Placement.at(x.toDouble, 0, z.toDouble, Math.toRadians(yaw.toDouble))
    val smoke = new Smoke(Vienna.sky(hour))
    val times = ArraySeq.newBuilder[Double]
    var drawn: Option[ProstorApp] = None
    val run = new HeadlessRun(300, script = { (frame, input) =>
      input.keys.set(GLFW_KEY_SPACE, isDown = true)
      for (app <- drawn; last <- Option(app.frames.history.completed) if frame > 150) times += last.gpuNs / 1e6
    })
    val started = System.nanoTime()
    Using.resource(new ProstorApp("Drift", width, height, run, environment = smoke, types = Town.types, hasRays = !places.contains("norays"),
      startWith = limits => limits.nearest(limits.withRaysIfDiscrete(driftSettings)))) { app =>
      drawn = Some(app)
      playDrift(app, smoke, Roadster.file().nn, start = DriftView.valueOf(view), from = from)
      app.savePng(Path.of(folder, s"$hour-$place.png"))
      val sorted = times.result().sorted
      println(f"$hour $place: ${sorted(sorted.size / 2)}%.2f ms, ${sorted(sorted.size * 95 / 100)}%.2f of the slow; all took ${(System.nanoTime() - started) / 1e9}%.1f s")
    }
  }
}
