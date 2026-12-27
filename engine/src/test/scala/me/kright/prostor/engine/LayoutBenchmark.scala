package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dVector}
import me.kright.prostor.scenefile.*
import me.kright.prostor.model.{Placement, SolidShape}

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.util.{Random, Using}

/** What a layout of many things takes to be read, changed, written and shown: `LayoutBenchmark <things>`, 100 000 of them at first. */
object LayoutBenchmark {
  private val rounds = 40

  def main(args: Array[String]): Unit = Using.resource(new ProstorApp("layout", 320, 200, new HeadlessRun(1_000_000))) { app =>
    val count = args.headOption.fold(100_000)(_.toInt)
    val random = new Random(1)
    val empty = Layout.empty(Path.of(""))
    val boxes = ArraySeq.tabulate(20)(i => LayoutShape(SolidShape.Box, Pga3dVector(1, 1 + i, 1)))
    val file = Files.createTempFile("prostor-scenefile", ".jsonl")
    val start = (0 until count).foldLeft(empty) { (layout, i) =>
      val place = Placement.at(random.between(-2000.0, 2000.0), 0, random.between(-2000.0, 2000.0), yaw = random.nextDouble())
      layout.withThing(LayoutThing(f"box-$i%06d", boxes(i % 20), place))
    }
    start.write(file)

    /** ms: the first, then the median of the later half */
    def time[T](what: String, times: Int = rounds)(action: => T): Unit = {
      val taken = ArraySeq.fill(times) {
        val begun = System.nanoTime()
        action
        (System.nanoTime() - begun) / 1e6
      }
      println(f"$what%-45s ${taken.head}%8.3f ${taken.drop(times / 2).sorted.apply(times / 4)}%8.3f")
    }

    println(f"$count things, ${Files.size(file) / 1e6}%.1f MB; ms, the first and later")
    time("read")(Layout.read(file))
    time("write")(start.write(file))
    val memory = usedBytes
    val read = Layout.read(file)
    println(f"${(usedBytes - memory).toDouble / count}%.0f bytes of the heap a thing")

    val before = usedBytes
    val yard = app.stand(read)
    println(f"${(usedBytes - before).toDouble / count}%.0f bytes of the heap a thing that stands")
    val name = f"box-${count / 2}%06d"
    var x = 0.0
    def moved: Layout = {
      x += 1
      yard.layout.moved(name, Placement.at(x, 0, 0))
    }
    time("moved", 2000)(moved)
    time("moved and shown", 400)(yard.show(moved))
    val same = Layout.read(file)
    yard.show(same)
    val again = Layout.read(file)
    var isSame = true
    time("shown: all of it read anew, nothing differs") {
      isSame = !isSame
      yard.show(if (isSame) same else again)
    }
    time("shown: nothing, then all of it", 20) {
      yard.show(empty)
      yard.show(same)
    }
    time("a turn of the loop with its drawing", 400) {
      app.nextFrame()
      app.draw(app.look(Pga3dMotor.id))
    }
    Files.delete(file)
  }

  private def usedBytes: Long = {
    for (_ <- 0 until 4) System.gc()
    Runtime.getRuntime.totalMemory - Runtime.getRuntime.freeMemory
  }
}
