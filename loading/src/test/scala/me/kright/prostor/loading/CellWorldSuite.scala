package me.kright.prostor.loading

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.importer.{ModelCache, TestFolders}
import me.kright.prostor.model.*
import me.kright.prostor.scene.*
import me.kright.prostor.view.{HdrPicture, Viewpoint}
import me.kright.prostor.vulkan.VulkanDevice
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.nio.file.Files
import java.util.concurrent.{ConcurrentLinkedQueue, Executor, ForkJoinPool}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.jdk.CollectionConverters.*
import scala.util.{Random, Using}

class CellWorldSuite extends SceneSuite {
  private val roomy = SceneLimits(geometryBytes = 64 << 20, objects = 1 << 14, materials = 1 << 14)
  /** 40 km */
  private val land = CellRange(-40, -40, 39, 39, 500)
  private val five = CellForm.doubling(side = 500, most = 8000)

  private def withStreamer[T](limits: SceneLimits = roomy, cache: ModelCache | Null = null, isAtOnce: Boolean = false, executor: Executor = ForkJoinPool.commonPool)(body: WorldStreamer => T)(using VulkanDevice): T =
    withScope { scope =>
      val scene = scope(new Scene(glsl, daylight, HdrPicture.formats(), new OneVersion(0), room = limits))
      body(scope(new WorldStreamer(scene, limits, cache, executor, isAtOnce, tell = _ => ())))
    }

  private def eye(at: Pga3dPoint, speed: Pga3dVector = Pga3dVector(0, 0, 0)): Viewpoint = looking(at, 64, 64).copy(forecast = speed)

  /** a turn of a loop; the scene is drawn into nothing, so that what left it is given back */
  private def turn(streamer: WorldStreamer, viewpoint: Viewpoint)(using VulkanDevice): Unit = {
    streamer.follow(viewpoint)
    device.queue.run("test/frame")(list => streamer.scene.select(list, viewpoint))
  }

  private def await(streamer: WorldStreamer, viewpoint: Viewpoint)(after: => Unit = ())(using VulkanDevice): Unit = {
    val endNs = System.nanoTime() + 60_000_000_000L
    while ({
      turn(streamer, viewpoint)
      after
      !streamer.isSettled
    }) assert(System.nanoTime() < endNs, "nothing settles")
  }

  private def taken(scene: Scene): (SceneSize, Int, Int) =
    (SceneSize(scene.geometry.taken - scene.geometry.returning, scene.images.taken - scene.images.returning), scene.objectsTaken - scene.tables.objects.slots.returning,
      scene.materialsTaken - scene.tables.materials.numbers.returning)

  private def area(cells: CellRange): Double = (cells.east - cells.west) * (cells.south - cells.north)

  /** each place once: by the world, and by what the scene draws */
  private def requireCovered(world: CellWorld, isEmpty: WorldCell => Boolean, where: => String): Unit = {
    val seen = world.squares.filter(_.isSeen)
    val covered = CellTrial.areaOf(seen.map(_.cell), world.cells)
    assert(covered == area(world.cells), s"$where: ${100 * covered / area(world.cells)} % are covered")
    val drawn = CellTrial.seenIn(world.streamer.scene).map(square => (square.cell, square.name)).toSet
    assert(drawn == seen.filterNot(square => isEmpty(square.cell)).map(square => (square.cell, square.form.name)).toSet, where)
  }

  for ((title, forms) <- ArraySeq(
    "five sides" -> five,
    "three sides, the finest in two forms, four by four made together" -> ArraySeq(CellForm(500, until = 300, name = "near"), CellForm(500, until = 1200, name = "middle"), CellForm(1000, until = 4000, together = 4), CellForm(4000, together = 2)),
    "squares made together that lie in several coarser ones" -> ArraySeq(CellForm(500, until = 300, name = "near"), CellForm(500, until = 1200, together = 4, name = "far"), CellForm(1000, until = 4000), CellForm(4000, together = 2)),
    "one side in three forms" -> ArraySeq(CellForm(500, until = 500, name = "near"), CellForm(500, until = 2500, name = "middle"), CellForm(500, together = 4, name = "far"))))
    deviceTest(s"$title: on flights and jumps each place is seen in one square, never in two and never in none, though makers are slow, fail or have nothing; and nothing of it stays") {
      val sea = (cell: WorldCell) => cell.west >= 8000
      val trial = new CellTrial(slowMs = 6, isSea = sea, fails = (cell, form) => form != forms.last && (cell.ix * 7 + cell.iz * 13) % 11 == 0)
      val cells = CellRange(-24, -24, 23, 23, 500)
      withStreamer() { streamer =>
        turn(streamer, eye(Pga3dPoint(0, 100, 0)))
        val before = taken(streamer.scene)
        val failed = mutable.HashSet[(WorldCell, CellForm)]()
        val world = new CellWorld(streamer, "trial", cells, forms, trial.isDivided, trial.box)(trial.things)
        world.onFailure((cell, form, why) => failed += ((cell, form)))
        val start = eye(Pga3dPoint(-9000, 60, -9000))
        while (world.shareOfAll < 1) turn(streamer, start)
        for (((at, speed), i) <- CellTrial.way(cells, frames = 1500, new Random(3)).zipWithIndex) {
          turn(streamer, eye(at, speed))
          requireCovered(world, sea, s"frame $i")
        }
        assert(failed.nonEmpty && failed.forall((cell, form) => (cell.ix * 7 + cell.iz * 13) % 11 == 0))
        await(streamer, start)()
        requireCovered(world, sea, "settled")
        for (square <- world.squares if square.isSeen && !sea(square.cell); finer <- forms.takeWhile(_ != square.form).lastOption) {
          val hasFailed = failed.exists((cell, _) => square.cell.contains(cell.middleX, cell.middleZ))
          assert(hasFailed || new WayAhead(start.position, start.position).distanceTo(trial.box(square.cell)) >= finer.until, s"$square is seen where $finer is wanted, and nothing in it has failed")
        }
        world.close()
        turn(streamer, start)
        turn(streamer, start)
        assert(streamer.all.isEmpty && streamer.scene.roots.isEmpty && taken(streamer.scene) == before)
      }
    }

  deviceTest("a world of 300 km holds no more than one of 60, and asks for no more, wherever one goes; what is far is there first") {
    val most = for (km <- ArraySeq(60, 300)) yield withStreamer() { streamer =>
      val half = km * 1000 / 500 / 2
      val trial = new CellTrial
      val world = new CellWorld(streamer, "wide", CellRange(-half, -half, half - 1, half - 1, 500), CellForm.doubling(500, 32_000), box = trial.box)(trial.things)
      val roots = Math.pow(Math.ceil(half / 64.0) * 2, 2).toInt
      val random = new Random(5)
      var held = 0
      for (i <- 0 until 4) {
        val at = eye(Pga3dPoint(random.between(-0.4, 0.4) * km * 1000, 100, random.between(-0.4, 0.4) * km * 1000))
        await(streamer, at) {
          held = Math.max(held, world.squares.size - roots)
        }
        requireCovered(world, _ => false, s"$km km, jump $i")
      }
      info(s"$km km: $held squares beside the $roots coarsest, ${trial.asked.get} asked for by four views")
      (held, trial.asked.get)
    }
    assert(most(1)._1 <= 1.5 * most(0)._1 && most.forall(_._1 < 3500))
  }

  deviceTest("open sea is asked for once and holds nothing in the scene, near by too, and what lies on land beside it is as fine as ever") {
    val sea = (cell: WorldCell) => cell.west >= 0
    val trial = new CellTrial(isSea = sea)
    withStreamer() { streamer =>
      val world = new CellWorld(streamer, "coast", land, five, trial.isDivided, trial.box)(trial.things)
      await(streamer, eye(Pga3dPoint(200, 10, 0)))()
      val (wet, dry) = world.squares.partition(square => sea(square.cell))
      assert(wet.forall(square => square.above == null && square.isThere && square.nodes.isEmpty) && dry.exists(_.form == five.head))
      assert(streamer.scene.roots.size == dry.size && trial.asked.get == wet.size + dry.size)
    }
  }

  deviceTest("squares that come and go are told once each, and their nodes stand in the scene then") {
    val trial = new CellTrial(slowMs = 2)
    withStreamer() { streamer =>
      val world = new CellWorld(streamer, "told", land, five, box = trial.box)(trial.things)
      val there = mutable.HashSet[CellSquare]()
      for ((at, speed) <- CellTrial.way(land, frames = 800, new Random(8))) {
        turn(streamer, eye(at, speed))
        for (square <- world.left) assert(there.remove(square), square)
        for (square <- world.arrived) assert(there.add(square) && square.nodes.nonEmpty && square.nodes.forall(_.isInScene), square)
        assert(there == world.squares.filter(_.isThere).toSet)
      }
    }
  }

  for ((title, isAtOnce, limits) <- Seq(("objects", false, roomy.copy(objects = 3000)), ("objects, in a run that waits", true, roomy.copy(objects = 3000)), ("geometry", false, roomy.copy(geometryBytes = 4 << 20)),
    ("geometry, in a run that waits", true, roomy.copy(geometryBytes = 4 << 20))))
    deviceTest(s"where the memory is short finer forms end nearer and the coarsest stay; where there is room again they reach as far as before: $title") {
      // the middle is twenty times as heavy as all else
      def isHeavy(cell: WorldCell): Boolean = Math.abs(cell.middleX) < 8000 && Math.abs(cell.middleZ) < 8000
      val (light, heavy) = (new CellTrial, new CellTrial(boxes = 20))
      withStreamer(limits, isAtOnce = isAtOnce) { streamer =>
        val wide = CellRange(-160, -160, 159, 159, 500)
        val world = new CellWorld(streamer, "heavy", wide, CellForm.doubling(500, 32_000), box = light.box)((cell, form) => (if (isHeavy(cell)) heavy else light).things(cell, form))
        val (far, middle) = (eye(Pga3dPoint(60_000, 20, 60_000)), eye(Pga3dPoint(0, 20, 0)))
        for (_ <- 0 until 2) {
          await(streamer, far)()
          assert(world.coarser == 1)
          await(streamer, middle)()
          assert(world.coarser > 1 && world.shareOfAll == 1 && streamer.coarser == 1)
          assert(streamer.scene.objectsTaken <= limits.objects)
          assert(world.squares.exists(square => square.isSeen && square.form == world.forms.head && square.cell.contains(0, 0)))
          requireCovered(world, _ => false, "heavy")
        }
      }
    }

  deviceTest("squares made together and kept are read again by the next run and not made; one that fails leaves the others, and a gap is not kept") {
    val folder = Files.createTempDirectory("prostor-cells").nn
    val forms = ArraySeq(CellForm(500, until = 700, name = "near"), CellForm(500, together = 4, isCached = true, name = "far"))
    val cells = CellRange(-8, -8, 7, 7, 500)
    val view = eye(Pga3dPoint(0, 10, 0))
    try {
      val asked = for (_ <- 0 until 2) yield withStreamer(cache = new ModelCache(folder)) { streamer =>
        val trial = new CellTrial
        val world = new CellWorld(streamer, "kept", cells, forms)(trial.things)
        await(streamer, view)()
        requireCovered(world, _ => false, "kept")
        assert(world.count(forms(1)) == 256)
        trial.asked.get - world.count(forms(0))
      }
      assert(asked == Seq(256, 0))
      val broken = WorldCell(-5, 3, 500)
      for (fails <- ArraySeq(true, false)) withStreamer(cache = new ModelCache(folder)) { streamer =>
        val trial = new CellTrial(fails = (cell, form) => fails && cell == broken && form == forms(1))
        val world = new CellWorld(streamer, "broken", cells, forms)(trial.things)
        val told = mutable.ArrayBuffer[(WorldCell, String)]()
        world.onFailure((cell, form, why) => told += ((cell, why.getMessage.nn)))
        await(streamer, view)()
        assert(world.count(forms(1)) == (if (fails) 255 else 256) && told.toSeq == (if (fails) Seq((broken, "no rocks at -5 3")) else Seq.empty))
      }
    } finally TestFolders.delete(folder)
  }

  deviceTest("what fails is thrown by `follow` once, where nobody takes it, and the world goes on without it") {
    val broken = WorldCell(0, 0, 500)
    val trial = new CellTrial(fails = (cell, form) => cell == broken)
    withStreamer() { streamer =>
      val world = new CellWorld(streamer, "thrown", land, five)(trial.things)
      val view = eye(Pga3dPoint(100, 10, 100))
      var thrown = 0
      while (!world.isSettled) try turn(streamer, view) catch {
        case why: ModelException =>
          assert(why.getMessage.nn.contains("0 0") && why.getMessage.nn.contains("500 m"), why.getMessage)
          thrown += 1
      }
      assert(thrown == 1)
      requireCovered(world, _ => false, "after it")
    }
  }

  deviceTest("closed at any moment it leaves nothing, and none of its makers is at work then") {
    withStreamer() { streamer =>
      val view = eye(Pga3dPoint(0, 30, 0))
      turn(streamer, view)
      val before = taken(streamer.scene)
      val atWork = new java.util.concurrent.atomic.AtomicInteger
      for (frames <- ArraySeq(0, 1, 2, 3, 5, 8, 20, 60, 200)) {
        val trial = new CellTrial(slowMs = 4)
        val world = new CellWorld(streamer, "closed", land, five, box = trial.box)((cell, form) => {
          atWork.incrementAndGet()
          try trial.things(cell, form) finally atWork.decrementAndGet()
        })
        for (_ <- 0 until frames) turn(streamer, view)
        world.close()
        assert(atWork.get == 0)
        await(streamer, view)()
        turn(streamer, view)
        assert(streamer.all.isEmpty && streamer.scene.roots.isEmpty && taken(streamer.scene) == before, s"after $frames frames")
      }
    }
  }

  deviceTest("a run without a window has all of it after one `follow`, asked for and drawn in the same order each time") {
    val orders = for (_ <- 0 until 2) yield withStreamer(isAtOnce = true) { streamer =>
      val trial = new CellTrial(slowMs = 1)
      val world = new CellWorld(streamer, "at once", land, five, box = trial.box)(trial.things)
      val order = for (x <- ArraySeq(0.0, 9000.0)) yield {
        world.follow(eye(Pga3dPoint(x, 10, 0)))
        assert(world.isSettled && world.shareOfFiner == 1)
        requireCovered(world, _ => false, s"at $x")
        CellTrial.seenIn(streamer.scene).map(_.toString)
      }
      order.flatten
    }
    assert(orders(0) == orders(1))
  }

  deviceTest("forms may end elsewhere from one frame to the next, and nothing else of them changes") {
    val trial = new CellTrial
    withStreamer() { streamer =>
      val world = new CellWorld(streamer, "ends", land, five, box = trial.box)(trial.things)
      val view = eye(Pga3dPoint(0, 10, 0))
      await(streamer, view)()
      val before = world.count(world.forms.head)
      world.forms = world.forms.map(form => form.copy(until = form.until / 4))
      await(streamer, view)()
      assert(world.count(world.forms.head) < before / 4 && world.count(world.forms.head) > 0)
      requireCovered(world, _ => false, "nearer")
      intercept[IllegalArgumentException](world.forms = five.tail)
    }
  }

  deviceTest("a coarsest form that has an end leaves nothing beyond it, and is around whoever goes on") {
    val trial = new CellTrial
    withStreamer() { streamer =>
      val world = new CellWorld(streamer, "end", CellRange(-10_000, -10_000, 9999, 9999, 500), ArraySeq(CellForm(500, until = 1500), CellForm(2000, until = 6000)), box = trial.box)(trial.things)
      for (x <- ArraySeq(0.0, 3000.0, 100_000.0)) {
        await(streamer, eye(Pga3dPoint(x, 10, 0)))()
        val seen = world.squares.filter(_.isSeen).map(_.cell)
        CellTrial.areaOf(seen, world.cells)
        assert(seen.forall(cell => Math.abs(cell.middleX - x) < 10_000) && seen.map(cell => cell.side * cell.side).sum > Math.PI * 6000 * 6000)
      }
    }
  }

  deviceTest("forms that do not lie in one another are refused, with what is right") {
    withStreamer() { streamer =>
      def refused(forms: CellForm*): String = intercept[IllegalArgumentException](new CellWorld(streamer, "wrong", land, ArraySeq.from(forms))((_, _) => ArraySeq.empty)).getMessage.nn

      assert(refused().contains("a form at least"))
      assert(refused(CellForm(1000)).contains("500"))
      assert(refused(CellForm(500, until = 500), CellForm(1250)).contains("multiple"))
      assert(refused(CellForm(500, until = 900), CellForm(1000, until = 800)).contains("not farther"))
      assert(refused(CellForm(500, until = 900), CellForm(500)).contains("`name`"))
    }
  }
}
