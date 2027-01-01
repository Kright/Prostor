package me.kright.prostor.region

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import java.util.concurrent.{ConcurrentLinkedQueue, ExecutionException, Executors}
import scala.collection.immutable.ArraySeq
import scala.util.Random

class RegionGroundSuite extends AnyFunSuite {
  import GroundTown.{first, land, onBorder, onStilts, post, second}

  private val ground = new RegionGround(GroundTown.region, executor = null, GroundTown.solids)
  private val told = new RegionPoint
  private val down = Pga3dVector(0, -1, 0)

  private def isIn(house: Building, x: Double, z: Double): Boolean = house.shape.contains(x, z)

  test("a street is lower than its pavement by a kerb, and between them a stone is not higher than the pavement") {
    ground.floorAt(100, land, 0, told)
    assert(told.kind == RegionGroundKind.Roadway && told.normalY > 0.99 && !told.isBridge && told.water == 0)
    val street = told.height
    ground.floorAt(100, land, 5.5, told)
    assert(told.kind == RegionGroundKind.Pavement && Math.abs(told.height - street - 0.12) < 0.02, told.height - street)
    for (i <- 0 to 100) assert(ground.floor(100, land, 4 + i * 0.01) - street < 0.14)
  }

  test("a place on a bridge has the deck under it, one below has the river with its bed") {
    ground.floorAt(330, land + 20, 0, told)
    assert(told.isBridge && told.kind == RegionGroundKind.Roadway && told.water == 0)
    val deck = told.height
    ground.floorAt(330, deck - 2, 0, told)
    assert(!told.isBridge && told.kind == RegionGroundKind.Water && told.water > 0.5 && told.height < deck - 2.5)
  }

  test("who drives along the rail of a bridge at whatever yaw does not leave it") {
    val random = new Random(3)
    for (_ <- 0 until 200) {
      val yaw = random.nextDouble() * 2 * Math.PI
      var place = Pga3dPoint(330, ground.floor(330, land + 20, 0), 0)
      for (_ <- 0 until 100 if place.x > 300 && place.x < 360) {
        place = ground.push(Pga3dPoint(place.x + 0.3 * Math.cos(yaw), place.y, place.z + 0.3 * Math.sin(yaw)), radius = 0.95)
        ground.floorAt(place.x, place.y, place.z, told)
        assert(told.isBridge, s"$place at $yaw")
        place = place.copy(y = told.height)
      }
    }
  }

  test("who goes against houses, a wall and a post stops before them, whatever way he goes") {
    val random = new Random(4)
    for (radius <- Vector(0.3, 0.95); _ <- 0 until 400) {
      val yaw = random.nextDouble() * 2 * Math.PI
      var place = Pga3dPoint(random.nextDouble() * 60 - 8, land, 10 + random.nextDouble() * 70)
      val isFree = ground.buildingAt(place) == null && (ground.push(place, radius) eq place)
      if (isFree) for (_ <- 0 until 200) {
        place = ground.push(Pga3dPoint(place.x + 0.12 * Math.cos(yaw), land, place.z + 0.12 * Math.sin(yaw)), radius)
        assert(!Vector(first, second, onBorder).exists(isIn(_, place.x, place.z)), place)
        assert(Math.hypot(place.x - post.foot.x, place.z - post.foot.z) > radius + post.radius - 1e-6 || ground.push(place, radius) != place)
      }
    }
  }

  test("a place that is free is given back as it is, one in the way by the shortest step") {
    val free = Pga3dPoint(27, land, 18)
    assert(ground.push(free, radius = 0.95) eq free)
    val near = ground.push(Pga3dPoint(27, land, 19.5), radius = 0.95)
    assert(near.x == 27 && Math.abs(near.z - 19.05) < 1e-9)
    val inside = ground.push(Pga3dPoint(27, land, 20.3), radius = 0.3)
    assert(inside.x == 27 && Math.abs(inside.z - 19.7) < 1e-9)
    val byWall = ground.push(Pga3dPoint(-80, land, 49.9), radius = 0.3)
    assert(Math.abs(byWall.z - (50 - 0.175 - 0.3)) < 1e-9)
  }

  test("a house on stilts is one to go under, and one over a wall is over it") {
    for (free <- Vector(Pga3dPoint(65, land, 20), Pga3dPoint(27, land + 9.5, 20), Pga3dPoint(-80, land + 2.2, 50))) assert(ground.push(free, radius = 0.5) eq free)
  }

  test("a wall between two houses that touch is not there") {
    assert(ground.walls(34, 25.5, radius = 4).isEmpty)
    val around = ground.walls(34, 20, radius = 1)
    assert(around.nonEmpty && around.forall(wall => Math.abs(wall.outwards.z + 1) < 1e-9 && wall.from.y < land && wall.from.y + wall.height > land + 8))
  }

  test("a shot meets the ground, a deck, a wall and a post, and stops at the first of them") {
    val deck = ground.floor(330, land + 20, 0)
    assert(Math.abs(ground.hit(Pga3dPoint(330, deck + 7, 0), down, within = 100) - 7) < 1e-6)
    val bed = ground.hit(Pga3dPoint(330, deck - 3, 0), down, within = 100)
    ground.floorAt(330, deck - 3, 0, told)
    assert(Math.abs(bed - (deck - 3 - told.height - told.water)) < 1e-6)
    assert(Math.abs(ground.hit(Pga3dPoint(27, land + 1, 10), Pga3dVector(0, 0, 1), within = 100) - 10) < 1e-6)
    assert(Math.abs(ground.hit(Pga3dPoint(0, land + 1, 30), Pga3dVector(0, 0, 1), within = 100) - 9.8) < 1e-6)
    assert(ground.hit(Pga3dPoint(27, land + 1, 10), Pga3dVector(0, 0, 1), within = 9).isInfinite)
    assert(ground.hit(Pga3dPoint(100, land - 3, 10), Pga3dVector(0, 0, 1), within = 9) == 0)
  }

  test("a shot that comes low over a street stops at the stone of the kerb") {
    val street = ground.floor(100, land, 0)
    val way = Pga3dVector(0, -0.01, 4.6).normalizedByNorm
    val far = ground.hit(Pga3dPoint(100, street + 0.05, 0), way, within = 100)
    assert(far > 4 && far < 4.7, far)
  }

  test("a shot over many squares falls where the ground is under it") {
    val random = new Random(5)
    for (_ <- 0 until 500) {
      val from = Pga3dPoint(random.nextDouble() * 900 - 450, land + 15 + random.nextDouble() * 20, random.nextDouble() * 900 - 450)
      val way = Pga3dVector(random.nextGaussian(), -Math.abs(random.nextGaussian()) - 0.3, random.nextGaussian()).normalizedByNorm
      val far = ground.hit(from, way, within = 500)
      if (!far.isInfinite) {
        val place = from + way * far
        ground.floorAt(place.x, place.y, place.z, told)
        val isOnFloor = Math.abs(told.height + told.water - place.y) < 0.13
        val isAtQuay = ground.floor(place.x + way.x * 0.02, place.y, place.z + way.z * 0.02) > place.y + way.y * 0.02
        assert(isOnFloor || isAtQuay || ground.walls(place.x, place.z, 0.05).nonEmpty || Math.hypot(place.x - post.foot.x, place.z - post.foot.z) < 0.21, s"$from $way $place ${told.height}")
      }
    }
  }

  test("a house is told by a place on its wall, on its roof and in it") {
    for ((place, house) <- Vector(Pga3dPoint(27, land + 4, 20) -> first, Pga3dPoint(41, land + 9, 25) -> second, Pga3dPoint(65, land + 5, 25) -> onStilts, Pga3dPoint(-6.9, land + 2, 65) -> onBorder, Pga3dPoint(6.9, land + 2, 65) -> onBorder))
      assert(ground.buildingAt(place).nn.id == house.id)
    assert(ground.buildingAt(Pga3dPoint(65, land + 0.5, 25)) == null && ground.buildingAt(Pga3dPoint(100, land, 100)) == null)
  }

  test("before a cell is read the bare land answers, and it is not known") {
    val waiting = new ConcurrentLinkedQueue[Runnable]
    val later = new RegionGround(GroundTown.region, waiting.add(_))
    later.floorAt(100, land, 0, told)
    assert(told.kind == null && Math.abs(told.height - land) < 0.3 && told.normalY > 0.99)
    assert(!later.isKnown(100, 0, radius = 20) && later.push(Pga3dPoint(27, land, 22)) == Pga3dPoint(27, land, 22))
    later.await(100, 0, radius = 20)
    assert(later.isKnown(100, 0, radius = 20) && later.push(Pga3dPoint(27, land, 20.2)).z < 20)
    waiting.forEach(_.run())
    later.floorAt(100, land, 0, told)
    assert(told.kind == RegionGroundKind.Roadway)
  }

  test("beyond the region another function answers, and all is known there") {
    val ground = new RegionGround(GroundTown.region, executor = null, beyond = (x, _) => x / 100)
    ground.floorAt(2000, 0, 0, told)
    assert(told.height == 20 && told.kind == null && Math.abs(told.normalX + 0.01) < 1e-4 && told.water == 0)
    assert(ground.isKnown(2000, 0, radius = 100) && Math.abs(ground.hit(Pga3dPoint(2000, 25, 0), down, within = 50) - 5) < 1e-6)
  }

  test("a cell that cannot be made is bare land for good, and who waits for it is told why") {
    val region = new RegionOfCells("broken", GroundTown.cells, GroundTown.region.heights)(_ => throw new IllegalStateException("no such cell"))
    val ground = new RegionGround(region, executor = _.run())
    assert(ground.isKnown(100, 0, radius = 5) && Math.abs(ground.floor(100, land, 0) - land) < 1)
    assert(intercept[ExecutionException](ground.await(100, 0, radius = 5)).getCause.nn.getMessage == "no such cell")
  }

  test("a house over the border is known on both sides, and the cell where it stands is not read again for it") {
    var reads = 0
    val counted = new RegionGround(GroundTown.region.changed("counted")({ cell =>
      reads += 1
      cell
    }), executor = null)
    for (x <- Vector(onBorder.foot.x + 6, onBorder.foot.x - 6)) assert(counted.buildingAt(Pga3dPoint(x, land + 1, onBorder.foot.z)) == onBorder, x)
    assert(reads == 2)
  }

  test("many threads get the same answers as one") {
    val workers = Executors.newFixedThreadPool(8).nn
    try {
      val shared = new RegionGround(GroundTown.region, executor = null, GroundTown.solids)
      ground.await(0, 0, radius = 499)
      val random = new Random(6)
      val places = ArraySeq.fill(2000)(Pga3dPoint(random.nextDouble() * 1000 - 500, land + random.nextDouble() * 8, random.nextDouble() * 200 - 100))
      def answers(of: RegionGround): ArraySeq[(Double, Pga3dPoint, Double)] = places.map(place => (of.floor(place.x, place.y, place.z), of.push(place, 0.9), of.hit(place, down, within = 50)))
      val alone = answers(ground)
      val told = ArraySeq.fill(16)(workers.submit { () =>
        shared.await(0, 0, radius = 499)
        answers(shared)
      }.nn).map(_.get.nn)
      assert(told.forall(_ == alone))
    } finally workers.shutdown()
  }
}
