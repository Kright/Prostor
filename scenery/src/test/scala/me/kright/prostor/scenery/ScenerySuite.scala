package me.kright.prostor.scenery

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.engine.{ExampleTests, HeadlessRun, ProstorApp}
import me.kright.prostor.importer.TestFolders
import me.kright.prostor.loading.{CellSquare, PartModel, WorldPart}
import me.kright.prostor.model.*
import me.kright.prostor.region.{Region, RegionCell}
import me.kright.prostor.scene.SceneNode
import me.kright.prostor.view.{ClearNoon, Viewpoint}
import me.kright.prostor.vulkan.{VulkanPhysicalDevice, VulkanValidation}

import java.nio.file.Files
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

class ScenerySuite extends ExampleTests {
  private val folder = Files.createTempDirectory("prostor-scenery").nn

  override def afterAll(): Unit = try super.afterAll() finally TestFolders.delete(folder)

  private def appOf(card: VulkanPhysicalDevice, loadsAtOnce: Boolean = true): ProstorApp =
    new ProstorApp("test", 480, 270, new HeadlessRun(100_000, loadsAtOnce = loadsAtOnce), environment = ClearNoon(), validation = VulkanValidation.Core, card = sameAs(card), cache = folder, types = Scenery.types, sceneLimits = Scenery.limits)

  private def frame(app: ProstorApp, eye: Placement)(follow: Viewpoint => Unit): Unit = {
    assert(app.nextFrame())
    val view = app.look(eye.pose)
    follow(view)
    app.draw(view)
  }

  private def await(app: ProstorApp, eye: Placement)(isDone: => Boolean)(follow: Viewpoint => Unit): Unit = {
    val until = System.nanoTime + 60_000_000_000L
    while (!isDone && System.nanoTime < until) frame(app, eye)(follow)
    assert(isDone)
  }

  private def isFine(square: CellSquare): Boolean = square.form.name == CellDetail.Near.toString || square.form.name == CellDetail.Middle.toString

  /** it counts what it is told of */
  private final class Counting extends BoxLayer {
    val came, went = ArrayBuffer[ShownCell]()
    var isClosed = false

    override def life(app: ProstorApp, region: Region): SceneryLife = new SceneryLife {
      override def arrived(cell: ShownCell, nodes: ArraySeq[SceneNode]): Unit = came += cell
      override def left(cell: ShownCell): Unit = went += cell
      override def follow(view: Viewpoint, dt: Double, hour: Double): Unit = ()
      override def close(): Unit = isClosed = true
    }
  }

  cardTest("on a fast flight and after a jump each place is seen in one form, never in two and never in none") { card =>
    Using.resource(appOf(card)) { app =>
      val scenery = new Scenery(app, MadeCity(side = 6000, housesInCell = 1), ArraySeq(new BoxLayer))

      def eyeAt(x: Double): Placement = Placement.looking(Pga3dPoint(x, 300, 0), Pga3dPoint(x + 1000, 0, 0))
      def seen(detail: CellDetail): Int = scenery.cells.squares.count(square => square.isSeen && square.form.name == detail.toString)
      def check(where: String): Unit = {
        val shown = scenery.cells.squares.filter(_.isSeen).map(_.cell)
        for (row <- -20 to 20; column <- -20 to 20; (x, z) = (column * 500.0 + 250, row * 500.0 + 250))
          assert(shown.count(cell => x > cell.west && x < cell.east && z > cell.north && z < cell.south) == 1, s"$x $z $where")
      }
      def settle(eye: Placement): Unit = await(app, eye)(scenery.isSettled)(scenery.follow)

      settle(eyeAt(-2800))
      check("at the start")
      assert(seen(CellDetail.Near) > 0 && seen(CellDetail.Middle) > seen(CellDetail.Near) && seen(CellDetail.Far) > 0)
      for (step <- 0 to 300) {
        frame(app, eyeAt(-2800 + step * 15))(scenery.follow)
        check(s"at step $step")
      }
      frame(app, eyeAt(-2800))(scenery.follow)
      check("at the jump")
      settle(eyeAt(-2800))
      check("after the jump")
      assert(scenery.cells.squares.exists(square => square.isSeen && square.form == scenery.cells.forms.head && square.cell == WorldCell.at(-2800, 0, RegionCell.side)))
    }
  }

  cardTest("what a layer cannot make of one cell is told once and left out, near and far, and all else of it and of its neighbours stands") { card =>
    val broken = WorldCell(0, 0, RegionCell.side)
    val eye = Placement.looking(Pga3dPoint(0, 200, -300), Pga3dPoint(0, 0, 300))
    Using.resource(appOf(card)) { app =>
      for (detail <- CellDetail.values) {
        val told = ArrayBuffer[String]()
        // each has a name of its own in the cache, where far forms are kept
        val region = MadeCity(side = 4000, housesInCell = 1 + detail.ordinal)
        Using.resource(new Scenery(app, region, ArraySeq(new BoxLayer((cell, of) => cell == broken && of == detail), new BoxLayer)).onFailure(told += _.getMessage.nn)) { scenery =>
          // that of a strong card, on any
          scenery.reach = SceneryReach()
          await(app, eye)(scenery.isSettled)(scenery.follow)
          assert(scenery.isReady && scenery.share == 1, detail)
          for (far <- scenery.cells.squares if !isFine(far)) assert(far.isThere && far.nodes.nonEmpty, s"$far is a hole, $detail")
          val finer = scenery.cells.squares.filter(square => square.cell == broken && isFine(square))
          assert(finer.map(_.form.name) == ArraySeq("Middle", "Near") && finer.forall(_.isThere))
          for (square <- finer) assert(scenery.nodesOf(square, layer = 1).size == 1 && scenery.nodesOf(square, layer = 0).size == (if (square.form.name == detail.toString) 0 else 1), s"$square of $detail")
          assert(told.length == 1 && told.head.contains("a roof without a house") && told.head.contains("cell 0 0") && told.head.contains(detail.toString), told)
        }
      }
    }
  }

  cardTest("two of them and parts of the program share one world: whoever follows it, each life is told once of all that comes and goes, and one that is closed leaves the others") { card =>
    val eye = Placement.looking(Pga3dPoint(0, 200, -300), Pga3dPoint(0, 0, 300))
    val away = Placement.looking(Pga3dPoint(0, 200, -30_000), Pga3dPoint(0, 0, 0))
    Using.resource(appOf(card, loadsAtOnce = false)) { app =>
      val rule = app.world.rule
      val own = app.world.add(WorldPart("its own", Pga3dAABB(Pga3dPoint(-1, 0, -1), Pga3dPoint(1, 1, 1)), PartModel(Placement.at(0, 0, 0))(Model(SolidMesh.box("box", -1, 0, -1, 1, 1, 1), Material("box")))))
      val layers = ArraySeq(new Counting, new Counting)
      val (first, second) = (new Scenery(app, MadeCity(side = 2000, housesInCell = 1), ArraySeq(layers(0))), new Scenery(app, MadeCity(side = 3000, housesInCell = 1), ArraySeq(layers(1))))

      def isSea(shown: ShownCell): Boolean = shown.cell.side > 32_000
      def thereOf(scenery: Scenery): Set[ShownCell] = scenery.cells.squares.filter(_.isThere).map(square => ShownCell(square.cell, if (isFine(square)) CellDetail.valueOf(square.form.name) else CellDetail.Far)).toSet
      def follow(view: Viewpoint): Unit = {
        app.world.follow(view)
        first.follow(view)
        second.follow(view)
      }

      await(app, eye)(first.isSettled && second.isSettled && own.isThere)(follow)
      frame(app, eye)(follow)
      for ((scenery, layer) <- ArraySeq(first, second).zip(layers)) {
        assert(layer.came.filterNot(isSea).toSet == thereOf(scenery) && layer.came.distinct.length == layer.came.length)
      }
      // all is settled yet where the eye was
      frame(app, away)(follow)
      await(app, away)(first.isSettled && second.isSettled)(follow)
      frame(app, away)(follow)
      for ((scenery, layer) <- ArraySeq(first, second).zip(layers)) {
        val left = thereOf(scenery)
        assert(left.forall(_.detail == CellDetail.Far) && layer.went.toSet == layer.came.filterNot(isSea).toSet -- left)
      }

      first.close()
      assert(layers(0).isClosed && !layers(1).isClosed && !app.scope.resources.contains(first))
      await(app, eye)(second.isSettled)(second.follow)
      assert(second.cells.squares.nonEmpty && own.isThere && (app.world.rule eq rule))
    }
    // closed with its app
  }

  cardTest("cars near a place are told as they are shown, one that is taken is gone, and the others stop before what the program puts in their way") { card =>
    Using.resource(appOf(card)) { app =>
      val region = MadeCity(side = 1000, housesInCell = 1)
      val scenery = new Scenery(app, region, ArraySeq(new TrafficLayer(region)))
      val eye = Placement.looking(Pga3dPoint(0, 150, 0), Pga3dPoint(100, 100, 0))
      for (_ <- 0 until 60) frame(app, eye)(scenery.follow(_))
      val traffic = scenery.traffic.nn
      val middle = Pga3dPoint(0, region.heights.land(0, 0), 0)
      val cars = traffic.near(middle, radius = 400)
      assert(cars.size > 5 && cars.exists(_.velocity.norm > 3) && traffic.near(middle, radius = 0.01).size <= 1)
      for (car <- cars) {
        assert((car.place.pose.origin - middle).norm < 400 + car.length / 2 && car.velocity.antiDotI(car.place.pose.axisZ) > -0.1)
        assert(Math.abs(scenery.ground.floor(car.place.pose.origin.x, car.place.pose.origin.y, car.place.pose.origin.z) - car.place.pose.origin.y) < 0.3)
      }

      val taken = cars.maxBy(_.velocity.norm)
      assert(traffic.take(taken) && !traffic.take(taken))
      def isThere(car: TrafficCar): Boolean = traffic.near(middle, radius = 2000).exists(other => other.number == car.number && other.life == car.life)
      assert(!isThere(taken))

      // the taken one stands where it was, across all of the street
      val wall = taken.place
      for (i <- 0 until 1200) frame(app, eye) { view =>
        traffic.obstacle(wall, Pga3dVector.zero, length = 5, width = 30)
        scenery.follow(view)
        // who was in it when it was put there drives out
        if (i > 180) for (car <- traffic.near(wall.pose.origin, radius = 8); at = wall.pose.reverseSandwich(car.place.pose.origin) if Math.abs(at.z) < 2.5 + car.length / 2 && Math.abs(car.place.pose.axisZ.antiDotI(wall.pose.axisZ)) > 0.9)
          assert(car.velocity.norm < 1, s"$car at $at")
      }
      assert(!isThere(taken))
    }
  }

  cardTest("in a run that loads at once all is there after the first frame, to the horizon") { card =>
    Using.resource(appOf(card)) { app =>
      val scenery = new Scenery(app, MadeCity(side = 1000, housesInCell = 1))
      assert(!scenery.isReady && scenery.share == 0)
      frame(app, Placement.looking(Pga3dPoint(0, 200, -300), Pga3dPoint(0, 0, 300)))(scenery.follow)
      assert(scenery.isReady && scenery.isSettled && scenery.share == 1 && scenery.homes > 0 && scenery.traffic != null)
      assert(scenery.land.height(20_000, 0) != scenery.land.height(0, 0) && scenery.region.attribution.isEmpty)
    }
  }
}
