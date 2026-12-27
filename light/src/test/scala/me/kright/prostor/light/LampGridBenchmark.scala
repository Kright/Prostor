package me.kright.prostor.light

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

import scala.collection.immutable.ArraySeq

/** What the CPU takes for the grid of a [[TestTown]], of towns of ten thousand lamps and of a stadium. */
object LampGridBenchmark {
  private val rounds = 400

  def main(args: Array[String]): Unit = {
    for ((name, beam, reach, count) <- Seq(("a town, balls of 30 m", Beam.point(1000), 30.0, 1000), ("the same, cones of 75 degrees", Beam.cone(1000, 1.1, 1.3), 30.0, 1000),
      ("balls of 63 m", Beam.point(4000), 63.0, 1000), ("ten towns, balls of 30 m", Beam.point(1000), 30.0, 10_000))) {
      show(name, TestTown.volumes(beam, reach, count))
    }
    // four masts of 75 lamps
    val stadium = ArraySeq.tabulate(300) { i =>
      val mast = Pga3dPoint(if (i % 4 < 2) 60 else -60, 40 + 0.02 * i, if (i % 2 == 0) 40 else -40)
      LampVolume(mast, reach = 200, axis = (Pga3dPoint(0.1 * (i % 40), 0, 0.1 * (i % 30)) - mast).normalizedByNorm, cosine = Math.cos(0.4))
    }
    show("a stadium, 300 of 200 m", stadium)
    show("a start of 40 cars, 80 of 200 m", ArraySeq.tabulate(80) { i =>
      LampVolume(Pga3dPoint(i % 8, 0.6, 5.0 * (i / 8)), reach = 200, axis = Pga3dVector(0, 0, 1), cosine = Math.cos(0.7))
    })
  }

  private def show(name: String, lamps: ArraySeq[LampVolume]): Unit = {
    val eye = Pga3dPoint(1.5, TestTown.ground + 1.5, -20)
    val still = new LampGrid
    val whole = median { round =>
      for (i <- lamps.indices) still.put(i, if (i > 0) lamps(i) else lamps(i).copy(reach = lamps(i).reach + 1e-3 * (round % 2)))
      still.update(eye)
    }
    val kilobytes = (still.near.bytes + still.whole.bytes) / 1024
    val cell = still.near.cell
    def driven = ArraySeq.tabulate(rounds * 10)(i => timed(still.update(eye + Pga3dVector(0, 0, 0.5 * (i % 1000))))).sorted
    for (_ <- 0 until 20) driven
    val drive = driven
    val moving = new LampGrid(LampGrid.roomOfMoving)
    val hundred = median { round =>
      for (i <- 0 until Math.min(100, lamps.size)) moving.put(i, lamps(i).copy(place = lamps(i).place + Pga3dVector(0, 0, 0.1 * (round % 100))))
      moving.update(eye)
    }
    println(f"$name: $whole%.3f ms, $kilobytes KB, cells of $cell%.0f m; a drive at 30 m/s ${drive.sum / drive.size}%.4f ms a frame, the worst of a hundred ${drive(drive.size * 99 / 100)}%.3f; " +
      f"its first hundred, moving: $hundred%.3f ms, ${(moving.near.bytes + moving.whole.bytes) / 1024.0}%.1f KB, cells of ${moving.near.cell}%.0f m")
  }

  private def timed(body: => Unit): Double = {
    val start = System.nanoTime()
    body
    (System.nanoTime() - start) / 1e6
  }

  private def median(body: Int => Unit): Double = ArraySeq.tabulate(rounds)(round => timed(body(round))).drop(rounds / 2).sorted.apply(rounds / 4)
}
