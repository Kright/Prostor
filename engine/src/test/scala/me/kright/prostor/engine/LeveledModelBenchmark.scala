package me.kright.prostor.engine

import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.loading.LeveledModel
import me.kright.prostor.model.Placement
import me.kright.prostor.vulkan.*

import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** What files take on the card at some grains, and how long a [[LeveledModel]] is made so: `LeveledModelBenchmark <files of glTF>`. The first run prepares them. */
object LeveledModelBenchmark {
  private val rounds = 20

  def main(files: Array[String]): Unit = Using.resource(new ProstorApp("levels", 320, 200, new HeadlessRun(1_000_000))) { app =>
    import app.given
    for (file <- files) Using.resource(LeveledModel.open(app.modelReaders.source(Path.of(file)), app.modelCache.nn, app.scene)) { tree =>
      tree.prepare(10)
      tree.show()
      app.scene.add(tree.model.nn, Placement.id)

      /** @return ms of `prepare` and of `show` */
      def become(grain: Double): (Double, Double) = {
        val begun = System.nanoTime()
        tree.prepare(grain)
        val prepared = System.nanoTime()
        tree.show()
        val shown = System.nanoTime()
        for (_ <- 0 until 4) {
          app.nextFrame()
          app.draw(app.look(Pga3dMotor.id))
        }
        ((prepared - begun) / 1e6, (shown - prepared) / 1e6)
      }

      for (grain <- ArraySeq(0.0, 0.003, 0.01, 0.03, 0.1, 0.3, 1.0)) {
        become(10)
        become(grain)
        val size = tree.costOf(1e9).goes
        val times = ArraySeq.fill(rounds) {
          become(1e9)
          become(grain)
        }
        def median(of: ((Double, Double)) => Double): Double = times.map(of).sorted.apply(rounds / 2)
        println(f"$file, $grain m: ${size.geometry.bytes / 1e6}%.2f MB of geometry and ${size.imageBytes / 1e6}%.2f of images beyond the coarsest that differ, prepare ${median(_._1)}%.1f ms, show ${median(_._2)}%.3f ms")
      }
    }
  }
}
