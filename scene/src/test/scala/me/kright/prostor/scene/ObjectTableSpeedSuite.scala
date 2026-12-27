package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dTranslator, Pga3dVector}
import me.kright.prostor.model.*
import me.kright.prostor.scene.gpu.{NodeMoves, ObjectTable, SceneTables}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.ThreadAllocations

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer
import scala.util.Random

/** What it takes to add, to move and to remove 100 000 objects, all in one frame. The times are told, not
 * checked; that nothing is allocated for an object is. */
class ObjectTableSpeedSuite extends SceneTablesSuite {
  private val objectCount = 100_000
  private val rounds = 14
  private val movesInRound = 10

  private def at(x: Double): Placement = Placement(Pga3dTranslator.addVector(Pga3dVector(x, 1, -x)).toMotor, scale = 1.5)

  private def places(count: Int): FlatArray[Placement] = FlatArray.from(ArraySeq.tabulate(count)(i => at(i)))

  private def model(children: ArraySeq[Node]): Model = {
    val part = MeshPart(TestParts.mesh(new Random(1), "box"), Material("plain"))
    new Model(Node("root", Placement.id, ArraySeq(part), children.map(_.mapParts(_ => part))), notes = ArraySeq.empty)
  }

  private val wheels = ArraySeq.tabulate(4)(i => Node(s"wheel$i", at(i), ArraySeq(MeshPart(TestParts.mesh(new Random(2), "wheel"), Material("tyre"))), ArraySeq.empty))

  private val forest = places(objectCount)
  private val alone = ArraySeq.tabulate(objectCount)(i => FlatArray.from(ArraySeq(at(i))))

  measured("a forest, each tree moved by its number", model(ArraySeq.empty)) { (objects, box) =>
    ArraySeq(objects.add(box, forest))
  } { (moves, roots, x) =>
    for (i <- 0 until objectCount) moves.move(roots(0), i, at(i + x))
  }

  measured("single objects", model(ArraySeq.empty)) { (objects, box) =>
    alone.map(objects.add(box, _))
  } { (moves, roots, x) =>
    roots.foreach(moves.move(_, at(x)))
  }

  measured("cars of a body and four wheels, all five moved", model(wheels)) { (objects, car) =>
    alone.take(objectCount / 5).map(objects.add(car, _))
  } { (moves, roots, x) =>
    roots.foreach { car =>
      moves.move(car, at(x))
      for (i <- 0 until 4) moves.move(car.children(i), at(i + x))
    }
  }

  deviceTest(s"20 models of 50 roots each go from among $objectCount roots, all of glass") {
    withScope { scope =>
      val tables = scope(new SceneTables(glsl, SceneSizes(objects = objectCount)))
      val pane = Model(TestParts.mesh(new Random(1), "pane"), Material("glass", transmission = 1))
      val others = tables.load(pane)
      alone.drop(1000).foreach(tables.objects.add(others, _))
      val times = for (_ <- 0 until 20) yield {
        val models = ArraySeq.fill(20)(tables.load(pane))
        for (i <- 0 until 1000) tables.objects.add(models(i % 20), alone(i))
        val begun = System.nanoTime()
        models.foreach(_.close())
        val ms = (System.nanoTime() - begun) / 1e6
        assert(tables.objects.slots.taken == objectCount - 1000)
        device.queue.run("test/update")(tables.update(_)).await()
        ms
      }
      info(f"ms: median ${times.sorted.apply(10)}%.2f, longest of the last ten ${times.takeRight(10).max}%.2f")
    }
  }

  private def measured(what: String, source: Model)(add: (ObjectTable, SceneModel) => ArraySeq[SceneNode])(move: (NodeMoves, ArraySeq[SceneNode], Double) => Unit): Unit = {
    deviceTest(s"$objectCount objects: $what") {
      withScope { scope =>
        val tables = scope(new SceneTables(glsl, SceneSizes(objects = objectCount)))
        val objects = tables.objects
        val loaded = tables.load(source)
        val times = mutable.LinkedHashMap[String, ArrayBuffer[Double]]()

        var bytes = 0L

        def note(name: String, ns: Long): Unit = times.getOrElseUpdate(name, ArrayBuffer()) += ns / 1e6

        def timed[T](name: String)(body: => T): T = {
          val begun = System.nanoTime()
          val result = body
          note(name, System.nanoTime() - begun)
          result
        }

        def update(after: String): Unit = {
          val list = device.queue.begin("test/update")
          bytes = ThreadAllocations.during(timed(s"update after $after")(tables.update(list)))
          list.end()
          device.queue.submit(list).await()
          assert(list.record.labelOf(list.record.rowCount - 1) == "changes")
          note(s"on the GPU after $after", list.record.gpuNsOf(list.record.rowCount - 1))
        }

        for (round <- 0 until rounds) {
          val roots = timed("add")(add(objects, loaded))
          assert(objects.slots.taken == objectCount)
          update("add")
          for (i <- 0 until movesInRound) {
            timed("move")(move(objects.moves, roots, (i + 1) * 0.01 + round))
            update("move")
          }
          assert(round < rounds / 2 || bytes < objectCount / 10, s"$bytes bytes allocated in round $round: more than LWJGL takes for its calls through FFM")
          timed("remove")(roots.foreach(objects.remove))
          update("remove")
          assert(objects.slots.taken == 0)
        }

        def warm(ms: ArrayBuffer[Double]): Double = ms.takeRight(ms.size / 2).sorted.apply(ms.size / 4)

        info(times.map((name, ms) => f"$name ${warm(ms)}%.2f").mkString("ms: ", ", ", ""))
      }
    }
  }
}
