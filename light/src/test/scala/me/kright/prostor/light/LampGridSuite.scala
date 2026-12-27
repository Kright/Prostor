package me.kright.prostor.light

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.TestCameras
import me.kright.prostor.vulkan.struct.GpuAddress
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Random

class LampGridSuite extends AnyFunSuite {
  private val beams = ArraySeq(Beam.point(100), Beam.cone(100, 0.1, 0.3), Beam.cone(100, 1.1, 1.4), Beam.cone(100, 1, 2), Beam.cone(100, 0.5, 3), Beam.picture(_ => 1, 1.4, 0.5))
  private val origin = Pga3dPoint(-70_003.7, 12.5, 100_001.1)
  private val ball = LampVolume.of(Lamp(Beam.point(1), LampColor.white, reach = 8), Pga3dMotor.id)

  private def anyLamp(random: Random): Lamp = Lamp(beams(random.nextInt(beams.size)), LampColor.white, reach = Math.pow(10, random.between(0.0, 3.3)))

  private def anyVolume(random: Random): LampVolume = {
    val far = Math.pow(10, random.between(0.5, 4.0))
    LampVolume.of(anyLamp(random), TestCameras.pose(random, limit = 1))
      .copy(place = origin + Pga3dVector(random.between(-far, far), random.between(-far, far) / 3, random.between(-far, far)))
  }

  private def isLit(lamp: LampVolume, place: Pga3dPoint): Boolean = {
    val toPlace = place - lamp.place
    lamp.reach > 0 && toPlace.norm < lamp.reach && toPlace.antiDotI(lamp.axis) >= toPlace.norm * lamp.cosine
  }

  /** near lamps, along their cones too */
  private def places(random: Random, lamps: ArraySeq[LampVolume], count: Int): ArraySeq[Pga3dPoint] = ArraySeq.fill(count) {
    val lamp = lamps(random.nextInt(lamps.size))
    val way = Pga3dVector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm
    lamp.place + (lamp.axis * random.between(0.0, 1.0) + way * random.between(0.0, 1.0)) * (lamp.reach * random.between(0.0, 1.1))
  }

  private def gridOf(lamps: LampVolume*): LampGrid = {
    val grid = new LampGrid
    for ((lamp, i) <- lamps.zipWithIndex) grid.put(i, lamp)
    grid.update(origin)
    grid
  }

  private def bytesOf(grid: LampGrid): Int = grid.near.bytes + grid.whole.bytes

  test("every lamp is found in every place it reaches, each once and in their order") {
    val random = new Random(1)
    var lit = 0
    for (_ <- 0 until 10) {
      val lamps = ArraySeq.fill(300)(anyVolume(random))
      val grid = gridOf(lamps*)
      for (place <- places(random, lamps, 3000)) {
        val found = grid.lampsAt(place)
        assert(found == found.distinct.sorted)
        if (grid.near.has(place)) {
          val across = grid.near.cell * Math.sqrt(3)
          for (i <- found) assert(lamps(i).isReaching(place.x, place.y, place.z, across * 1.01), s"${lamps(i)} is far from $place")
        }
        for (i <- lamps.indices if isLit(lamps(i), place)) {
          assert(found.contains(i), s"$place has no ${lamps(i)}")
          lit += 1
        }
      }
    }
    assert(lit > 10_000)
  }

  test("in a town of a thousand lamps a place has eight of them at most, wherever it is, and few near the viewpoint") {
    val town = TestTown.volumes(Beam.point(1000))
    val grid = gridOf(town*)
    val counts = places(new Random(2), town, 20_000).map(grid.lampsAt(_).size)
    info(s"${counts.sum / 20_000.0} lamps, ${grid.whole.bytes} bytes")
    assert(counts.max <= 8 && counts.sum < 4.6 * 20_000 && bytesOf(grid) < 1_000_000)

    val random = new Random(2)
    val street = ArraySeq.fill(2000)(Pga3dPoint(random.between(-5.0, 5.0), TestTown.ground, random.between(-45.0, 45.0)))
    grid.update(Pga3dPoint(0, TestTown.ground + 2, 0))
    val near = street.map(grid.lampsAt(_).size).sum
    grid.update(Pga3dPoint(0, 0, 1e5))
    val whole = street.map(grid.lampsAt(_).size).sum
    info(s"${near / 2000.0} on a street near the viewpoint, ${whole / 2000.0} far from it")
    assert(near < 0.8 * whole && near < 4 * 2000)
  }

  test("lamps that all reach one place are in few cells, though a few small ones are among them") {
    val random = new Random(3)
    def near(reach: Double): LampVolume = ball.copy(place = origin + TestCameras.vector(random, limit = 3), reach = reach)

    val stadium = ArraySeq.fill(300)(near(100))
    val grid = gridOf(stadium*)
    info(s"${bytesOf(grid) / 300} bytes a lamp")
    assert(grid.lampsAt(origin).size == 300 && bytesOf(grid) < 1_200_000)

    val withSmall = gridOf((stadium ++ ArraySeq.fill(3)(near(0.5)))*)
    assert(bytesOf(withSmall) < 1.2 * bytesOf(grid))
  }

  test("cells near the viewpoint grow with the reach of the lamps and as they are more, and with less room") {
    val random = new Random(6)
    def cellOf(count: Int, reach: Double, room: Int): Double = {
      val grid = new LampGrid(room)
      for (i <- 0 until count) grid.put(i, ball.copy(place = origin + TestCameras.vector(random, limit = 100), reach = reach))
      grid.update(origin)
      grid.near.cell
    }

    assert(ArraySeq(10.0, 30.0, 100.0).map(cellOf(100, _, LampGrid.roomOfStill)) == ArraySeq(4.0, 4.0, 16.0))
    assert(ArraySeq(10, 1000, 10_000).map(cellOf(_, 30, LampGrid.roomOfStill)) == ArraySeq(4.0, 8.0, 16.0))
    assert(cellOf(100, 30, LampGrid.roomOfMoving) == 16 && cellOf(10_000, 1000, room = 1) == 64)
  }

  test("a cube is said to be all in the light only if it is, and out of it only if it is") {
    val random = new Random(7)
    var all, none = 0
    for (_ <- 0 until 20_000) {
      val lamp = anyVolume(random).copy(place = origin, reach = 20)
      val half = random.between(0.5, 5.0)
      val middle = TestCameras.vector(random, limit = 20)
      val lit = ArraySeq.fill(20)(isLit(lamp, origin + middle + TestCameras.vector(random, limit = half)))
      if (lamp.isAllOver(middle.x, middle.y, middle.z, half)) {
        all += 1
        assert(!lit.contains(false), s"$lamp, $middle, $half")
      }
      if (!lamp.isConeMeetingCube(middle.x, middle.y, middle.z, half)) {
        none += 1
        assert(!lit.contains(true), s"$lamp, $middle, $half")
      }
    }
    assert(all > 1000 && none > 5000)
  }

  test("a cone is in fewer cells than its ball, and in none behind it") {
    def countOf(cone: LampVolume, isHere: Double => Boolean): Int = {
      val grid = gridOf(ArraySeq.fill(9)(cone)*)
      (for (x <- -60 to 60 by 4; y <- -60 to 60 by 4; z <- -60 to 60 by 4 if isHere(x) && grid.lampsAt(cone.place + Pga3dVector(x, y, z)).nonEmpty) yield 1).size
    }

    val whole = ball.copy(place = origin, reach = 60, axis = Pga3dVector(1, 0, 0))
    for ((outer, most) <- Seq((0.05, 0.2), (0.7, 0.4), (1.3, 0.75))) {
      val cone = whole.copy(cosine = Math.cos(outer))
      val share = countOf(cone, _ => true).toDouble / countOf(whole, _ => true)
      assert(share > 0 && share < most, s"$outer rad")
      assert(countOf(cone, _ < -30) == 0)
    }
  }

  test("a grid whose lamps come, move and go is as one filled at once, and is built only when one has changed") {
    val random = new Random(4)
    val lamps = Array.fill(150)(anyVolume(random))
    val grid = gridOf(lamps*)
    assert(!grid.update(origin))
    for (_ <- 0 until 100) {
      val i = random.nextInt(lamps.length)
      grid.put(i, lamps(i).copy(axis = lamps(i).axis))
      assert(!grid.update(origin), "the same lamp")

      val wasThere = lamps(i).reach > 0
      lamps(i) = if (random.nextInt(3) == 0) LampVolume.none else anyVolume(random)
      if (lamps(i) == LampVolume.none) grid.remove(i) else grid.put(i, lamps(i))
      assert(grid.update(origin) == (wasThere || lamps(i).reach > 0))
      val fresh = gridOf(lamps*)
      assert(bytesOf(grid) == bytesOf(fresh) && grid.end == lamps.lastIndexWhere(_.reach > 0) + 1)
      for (place <- places(random, lamps.to(ArraySeq), 20) ++ ArraySeq.fill(20)(anyVolume(random).place)) {
        assert(grid.lampsAt(place) == fresh.lampsAt(place))
        if (fresh.whole.has(place)) assert(grid.whole.lampsAt(place) == fresh.whole.lampsAt(place))
      }
    }
    grid.remove(777)
    assert(!grid.update(origin))
  }

  for ((room, cell, step) <- ArraySeq((LampGrid.roomOfStill, 4, 16), (24_000, 8, 32), (4_000, 16, 64))) {
    test(s"a viewpoint that goes about has cells of $cell m around it, of which few are built each $step m, the same as if all were") {
      val random = new Random(5)
      val lamps = ArraySeq.fill(300)(anyVolume(random)).map(lamp => lamp.copy(reach = Math.min(lamp.reach, 25)))
      def filled(): LampGrid = {
        val grid = new LampGrid(room)
        for ((lamp, i) <- lamps.zipWithIndex) grid.put(i, lamp)
        grid
      }

      val grid = filled()
      grid.update(origin)
      var eye = origin
      var built, blocks = 0
      for (i <- 0 until 400) {
        val turn = 2 * Math.PI * i / 400
        eye = eye + Pga3dVector(5 * Math.cos(turn), 2 * Math.cos(5 * turn), 5 * Math.sin(turn))
        if (grid.update(eye)) {
          built += 1
          blocks += grid.near.blocksBuilt
          val fresh = filled()
          fresh.update(grid.near.corner + Pga3dVector(128, 40, 128))
          assert(grid.near.cell == cell && fresh.near.corner == grid.near.corner && fresh.near.bytes == grid.near.bytes)
          for (_ <- 0 until 500) {
            val place = grid.near.corner + Pga3dVector(random.between(0.0, 256.0), random.between(0.0, 64.0), random.between(0.0, 256.0))
            assert(grid.near.lampsAt(place) == fresh.near.lampsAt(place))
          }
        }
        for (_ <- 0 until 20) {
          val place = eye + TestCameras.vector(random, limit = 70)
          val found = grid.lampsAt(place)
          for (k <- lamps.indices if isLit(lamps(k), place)) assert(found.contains(k))
          for (k <- found) assert(lamps(k).isReaching(place.x, place.y, place.z, radius = 1.74 * cell) || !grid.near.has(place))
        }
        val around = 128 - 0.75 * step - 0.01
        assert(grid.near.has(eye + Pga3dVector(around, 11, around)) && grid.near.has(eye - Pga3dVector(around, 27, around)))
      }
      val share = blocks * Math.pow(cell, 3) / (built * 1024.0 * 64)
      info(f"built $built times, $share%.2f of all blocks at a time")
      assert(built > 10 && built < 200 && share < 0.2 + 0.04 * cell)
    }
  }

  test("a lamp that changes far from the viewpoint leaves all near it, one near it builds what it shines into alone") {
    val far = ball.copy(place = origin + Pga3dVector(1000, 0, 0))
    val grid = gridOf(far)
    val before = grid.near.bytes
    val corner = grid.near.corner
    def blocksInRow: Int = grid.near.row(GpuAddress(0), origin).wide

    grid.put(1, far)
    assert(blocksInRow == 0 && grid.near.isEmpty && !grid.near.update(origin, grid.volumes) && grid.update(origin + Pga3dVector(0, 5, 0)) && grid.near.corner == corner)
    grid.put(1, far.copy(place = origin))
    assert(grid.update(origin) && grid.near.bytes > before && grid.near.blocksBuilt <= 8 && blocksInRow == 16)
    grid.put(2, far.copy(place = origin + Pga3dVector(100, 0, 100)))
    assert(grid.update(origin) && grid.near.blocksBuilt <= 8)
    grid.remove(2)
    grid.put(1, far)
    assert(grid.update(origin) && grid.near.isEmpty && grid.near.bytes == before && grid.lampsAt(origin).isEmpty)
  }

  test("two lamps far from the viewpoint, one beside the other along any axis, are found up to their reach") {
    val far = origin + Pga3dVector(1000, 0, 0)
    for (axis <- ArraySeq(Pga3dVector(1, 0, 0), Pga3dVector(0, 1, 0), Pga3dVector(0, 0, 1))) {
      val grid = gridOf(ball.copy(place = far), ball.copy(place = far + axis * 200))
      assert(grid.lampsAt(far - axis * (0.99 * ball.reach)) == ArraySeq(0), s"$axis")
      assert(grid.lampsAt(far + axis * (200 + 0.99 * ball.reach)) == ArraySeq(1), s"$axis")
      assert(grid.lampsAt(far - axis * (1.01 * ball.reach)).isEmpty && grid.lampsAt(far + axis * (200 + 1.01 * ball.reach)).isEmpty, s"$axis")
    }
  }

  test("each part of a lamp's volume that changes is noticed") {
    val cone = ball.copy(cosine = 0.5)
    val axes = ArraySeq(Pga3dVector(1, 0, 0), Pga3dVector(0, 1, 0))
    val places = ArraySeq(Pga3dPoint(1, 0, 0), Pga3dPoint(0, 1, 0), Pga3dPoint(0, 0, 1))
    for (volume <- ArraySeq(ball, cone)) {
      val grid = gridOf(volume)
      val others = ArraySeq(volume.copy(reach = 9), volume.copy(cosine = 0.4)) ++ places.map(place => volume.copy(place = place)) ++
        (if (volume == cone) axes.map(axis => volume.copy(axis = axis)) else ArraySeq.empty[LampVolume])
      for (other <- others) {
        grid.put(0, other)
        assert(grid.update(origin), s"$other")
        grid.put(0, volume)
        assert(grid.update(origin), s"$other")
      }
    }
  }

  test("a lamp that shines all around is not put anew when it turns") {
    val grid = gridOf(ball)
    grid.put(0, ball.copy(axis = Pga3dVector(1, 0, 0)))
    assert(!grid.update(origin))
  }

  test("no lamps, one, those of no reach, far from each other") {
    val zero = Pga3dPoint(0, 0, 0)
    val empty = new LampGrid
    assert(empty.update(zero) && !empty.update(zero) && empty.lampsAt(zero).isEmpty && empty.end == 0)
    val dark = gridOf(ball.copy(reach = 0))
    assert(dark.lampsAt(zero).isEmpty && dark.end == 0)
    val one = gridOf(ball)
    for (x <- Seq(-7.99, 0.0, 7.99)) assert(one.lampsAt(Pga3dPoint(x, 0, 0)) == ArraySeq(0))
    for (x <- Seq(-8.01, 8.01, 1e9)) assert(one.lampsAt(Pga3dPoint(x, 0, 0)).isEmpty)
    one.remove(0)
    assert(one.update(zero) && one.lampsAt(zero).isEmpty && one.end == 0)

    val apart = gridOf(ArraySeq.tabulate(20)(i => ball.copy(place = Pga3dPoint(if (i < 10) 0 else 1e6, 0, 0)))*)
    assert(apart.lampsAt(zero) == (0 until 10) && apart.lampsAt(Pga3dPoint(1e6, 0, 0)) == (10 until 20) && apart.lampsAt(Pga3dPoint(5e5, 0, 0)).isEmpty)
  }
}
