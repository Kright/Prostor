package me.kright.prostor.examples.street

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.vulkan.VulkanFormat

import java.util.concurrent.locks.LockSupport
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** What the frames of a drive along a street take while its settings change, 1280×800, without validation and without a window. Pipelines are compiled only
 * with the caches of the driver off: `__GL_SHADER_DISK_CACHE=0`, `MESA_SHADER_CACHE_DISABLE=true`. Arguments: a part of the name of a device, frames a second. */
object SettingsBenchmark {
  def main(args: Array[String]): Unit = {
    val run = new HeadlessRun(Int.MaxValue, loadsAtOnce = false)
    val periodNs = 1_000_000_000L / args(1).toInt
    Using.resource(new ProstorApp("bench", 1280, 800, run, card = _.devices.find(_.name.contains(args(0))).orNull)) { app =>
      buildStreet(app, period = 120)
      val camera = new FlyingCamera(Pga3dPoint(0, 2, -8))
      var next = System.nanoTime()

      /** ms from the wait for the frame before to the end of `draw`; the rest of the period is slept */
      def frame(): Double = {
        while (System.nanoTime() < next) LockSupport.parkNanos(next - System.nanoTime())
        val begun = System.nanoTime()
        next = Math.max(next + periodNs, begun)
        app.nextFrame()
        camera.position = Pga3dPoint(0, 2, app.frameNumber * 0.1 % 100)
        app.draw(app.look(camera.pose))
        (System.nanoTime() - begun) / 1e6
      }

      def frames(count: Int): ArrayBuffer[Double] = ArrayBuffer.fill(count)(frame())

      def told(times: ArrayBuffer[Double]): String = {
        val sorted = times.sorted
        f"median ${sorted(sorted.size / 2)}%.2f, longest ${sorted.last}%.2f, ${times.count(_ * 1e6 > periodNs)} over the period"
      }

      // the models come
      frames(10 * args(1).toInt)
      for (_ <- 0 until 3) println(s"without a change: ${told(frames(300))}")
      println(app.report)
      for (round <- 1 to 2; settings <- Seq(
        AppSettings(samples = 1),
        AppSettings(samples = 4, color = VulkanFormat.B10G11R11Float),
        AppSettings(samples = 8, scale = 0.7),
        AppSettings())) {
        app.settings = settings
        val asked = System.nanoTime()
        val meanwhile = ArrayBuffer[Double]()
        while (app.isChanging) meanwhile += frame()
        val took = (System.nanoTime() - asked) / 1e6
        assert(app.settings == settings, app.settingsFailure)
        val change = meanwhile.remove(meanwhile.size - 1)
        println(f"round $round, ${settings.samples} samples, ${settings.color}, scale ${settings.scale}: $took%.0f ms, ${meanwhile.size} frames before: ${if (meanwhile.isEmpty) "" else told(meanwhile)}; the change: $change%.2f; after: ${told(frames(300))}")
      }
    }
  }
}
