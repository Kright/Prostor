package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dTranslator, Pga3dVector}

import java.nio.file.Path
import java.security.MessageDigest
import java.util.concurrent.locks.LockSupport
import java.util.{HexFormat, Locale}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** From `app.load` to a picture that the GPU is done with, beside a loop, again and again in one program.
 *
 * Arguments: frames a second; the folder of the cache, "none" for none; "cold" takes its files out of the cache of the system before each round, "warm" does not;
 * how many rounds; files of glTF, all asked for at once. */
object PreparedModelsBenchmark {
  def main(args: Array[String]): Unit = {
    Locale.setDefault(Locale.ROOT)
    val periodNs = 1_000_000_000L / args(0).toInt
    val cache = if (args(1) == "none") null else Path.of(args(1))
    val files = ArraySeq.from(args.drop(4)).map(Path.of(_))
    Using.resource(new ProstorApp("loading", 1280, 800, new HeadlessRun(frames = Int.MaxValue, loadsAtOnce = false), cache = cache)) { app =>
      import app.given
      var next = System.nanoTime()

      /** @return its length in ms */
      def turn(): Double = {
        next = Math.max(next + periodNs, System.nanoTime())
        while (System.nanoTime() < next) LockSupport.parkNanos(next - System.nanoTime())
        val began = System.nanoTime()
        app.nextFrame()
        app.draw(app.look(Pga3dTranslator.addVector(Pga3dVector(0, 2, -20)).toMotor, fovY = 1.0))
        (System.nanoTime() - began) / 1e6
      }

      app.scene
      for (_ <- 0 until 300) turn()
      for (round <- 0 until args(3).toInt) {
        if (cache != null && args(2) == "cold") forget(cache)
        val start = System.nanoTime()
        val models = files.map(app.load)
        val turns = ArrayBuffer[Double]()
        while (!models.forall(_.isLoaded)) turns += turn()
        turns += turn()
        app.device.queue.flush().await()
        val ms = (System.nanoTime() - start) / 1e6
        val hash = HexFormat.of.formatHex(MessageDigest.getInstance("SHA-1").digest(LightBytes.of(app))).take(12)
        println(f"round $round: $ms%.0f ms, ${turns.size} turns, the longest ${turns.max}%.1f ms, number ${turns.indexOf(turns.max) + 1}; light $hash; notes: ${models.flatMap(_.notes).count(_.contains("cache"))} of the cache")
        models.foreach(_.close())
        for (_ <- 0 until 60) turn()
      }
    }
  }

  private def forget(folder: Path): Unit =
    new ProcessBuilder("sh", "-c", """find "$0" -type f -exec dd of={} oflag=nocache conv=notrunc,fdatasync count=0 status=none \;""", folder.toString).inheritIO().start().waitFor()
}
