package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.examples.street.{CarModel, Vienna, buildSquare}
import me.kright.prostor.view.Environment
import me.kright.prostor.smoke.{Smoke, SmokeKind, SmokeSettings}

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** What the surfaces of a scene pay for smoke, ms on the GPU of all passes that draw into the picture: under a sky alone, in a smoke without a puff and amid it. Each in its turn, five
 * times over: tools/deck run drift me.kright.prostor.examples.drift.smokeSceneBenchmark 1280 800 light */
@main def smokeSceneBenchmark(width: Int, height: Int, settings: String): Unit = {
  def smokeOverSky(): Smoke = {
    val smoke = new Smoke(Vienna.sky(17))
    if (settings == "light") smoke.settings = SmokeSettings.light
    smoke
  }

  val variants = ArraySeq[(String, () => Environment, Boolean)](
    ("a sky", () => Vienna.sky(17), false),
    ("no puff", () => smokeOverSky(), false),
    ("smoke", () => smokeOverSky(), true))
  val times = for (_ <- 0 until 5; (name, environment, isSmoking) <- variants) yield name -> timeOf(width, height, environment(), isSmoking)
  for ((name, _, _) <- variants) {
    val ofOne = times.filter(_._1 == name).map(_._2).sorted
    println(f"$width x $height, $name%-8s ${ofOne(2)}%.3f, from ${ofOne.head}%.3f to ${ofOne.last}%.3f")
  }
}

/** the median of 300 frames */
private def timeOf(width: Int, height: Int, environment: Environment, isSmoking: Boolean): Double = {
  Using.resource(new ProstorApp("bench", width, height, new HeadlessRun(Int.MaxValue), environment = environment)) { app =>
    buildSquare(app)
    app.build("car")(CarModel())
    environment match {
      case smoke: Smoke if isSmoking =>
        val sources = ArraySeq.fill(6)(smoke.source(SmokeKind.tyre))
        for (i <- 0 until 600) {
          for ((source, k) <- sources.zipWithIndex) {
            val angle = Math.PI / 3 * k + 0.01 * i
            source.emit(Pga3dPoint(6 * Math.sin(angle), 0.1, 6 * Math.cos(angle)), Pga3dVector(0, 0.5, 0), amount = 12)
          }
          smoke.advance(1.0 / 60)
        }
      case _ => ()
    }
    val camera = new FlyingCamera(Pga3dPoint(0, 2, -9))
    camera.lookAt(Pga3dPoint(0, 1, 0))
    val times = for (_ <- 0 until 500) yield {
      app.nextFrame()
      app.draw(app.look(camera.pose))
      Option(app.frames.history.completed).fold(0.0) { frame =>
        val record = frame.record
        (0 until record.rowCount).filter(row => record.labelOf(row).startsWith("main/")).map(row => record.gpuNsOf(row) / 1e6).sum
      }
    }
    times.drop(200).sorted.apply(150)
  }
}
