package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dVector}
import me.kright.prostor.scenefile.{Layout, LayoutShape, LayoutThing}
import me.kright.prostor.model.{Placement, SolidShape}

import java.nio.file.Path
import scala.util.Using

/** What a side that follows the mouse costs a turn of the loop: `ShapeBenchmark <things that stand around>`. */
object ShapeBenchmark {
  def main(args: Array[String]): Unit = Using.resource(new ProstorApp("shapes", 1280, 720, new HeadlessRun(1_000_000))) { app =>
    val count = args.headOption.fold(1000)(_.toInt)

    def time(action: => Unit): Double = {
      val begun = System.nanoTime()
      action
      (System.nanoTime() - begun) / 1e6
    }

    def turn(): Unit = {
      app.nextFrame()
      app.draw(app.look(Pga3dMotor.id))
    }

    val town = (0 until count).foldLeft(Layout.empty(Path.of(""))) { (layout, i) =>
      val shape = LayoutShape(SolidShape.fromOrdinal(i % 5), Pga3dVector(1 + 0.001 * i, 2, 1), hasGrid = true)
      layout.withThing(LayoutThing(f"shape-$i%05d", shape, Placement.at(i % 40 - 20, 0, 5 + i / 40)))
    }
    turn()
    var yard = app.stand(Layout.empty(Path.of("")))
    println(f"$count things of $count sizes stand after ${time(yard.show(town))}%.1f ms")
    for (_ <- 0 until 200) turn()

    println(f"${"ms: the first, median, 99 %, the most"}%-40s")
    for (size <- Seq(1.0, 40.0); kind <- SolidShape.values) {
      val taken = Array.tabulate(600) { i =>
        val shape = LayoutShape(kind, Pga3dVector(size + 0.01 * i, 2, size), hasGrid = true)
        val ms = time(yard.show(yard.layout.withThing(LayoutThing("pulled", shape, Placement.at(0, 0, 5)))))
        turn()
        ms
      }
      val sorted = taken.sorted
      println(f"$kind%-10s of $size%4.0f m ${taken(0)}%8.3f ${sorted(300)}%8.3f ${sorted(594)}%8.3f ${sorted(599)}%8.3f")
    }
  }
}
