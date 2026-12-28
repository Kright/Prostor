package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.{Material, Model}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** what stands and goes along a road */
class RoadThingsSuite extends AnyFunSuite {
  private val hills = Lands.hills(high = 40, seed = 5)
  private val steel = Material("steel")
  private val ring = Array.tabulate(12)(i => Pga3dPoint(150 * Math.cos(i * Math.PI / 6), 0, 110 * Math.sin(i * Math.PI / 6)))
  private val land = Land(hills).withRoads(Road.asphalt(ring, width = 10, isClosed = true, tilt = RoadTilt.forSpeed(25, most = 0.15)))
  private val track = land.roadLines(0)

  private def corners(model: Model): ArraySeq[Pga3dPoint] =
    for (part <- model.root.parts; i <- 0 until part.mesh.positions.size) yield model.root.place(part.mesh.positions(i))

  private def metresAlong(point: Pga3dPoint): Double = track.metresTo(track.nearest(point.x, point.z))

  private def asideOf(point: Pga3dPoint): Double = track.aside(point.x, point.z, track.nearest(point.x, point.z))

  test("a place on a road is on its surface, looks along it and leans with it") {
    for (along <- 0 to track.length.toInt by 9; aside <- Seq(-4.0, 0.0, 4.0)) {
      val place = track.place(along, aside)
      val at = place.pose.origin
      assert(Math.abs(at.y - land.height(at.x, at.z)) < 0.02 && Math.abs(asideOf(at) - aside) < 0.03, s"at $along, $aside")
      val ahead = place.pose.axisZ
      val (from, to) = (track.point(Math.max(along - 1, 0)), track.point(Math.min(along + 1, track.length)))
      assert((ahead - (to - from).normalizedByNorm).norm < 0.02)
      assert(Math.abs(Math.asin(place.pose.axisX.y) - track.tilt(along)) < 0.01 && Math.abs(track.tilt(along)) > 0.1)
    }
  }

  test("a place beside a road is on the land there") {
    for (along <- 0 to track.length.toInt by 9; aside <- Seq(-20.0, -8.0, 8.0, 20.0)) {
      val at = track.place(along, aside).pose.origin
      assert(Math.abs(at.y - land.height(at.x, at.z)) < 1e-9)
    }
  }

  test("things along a road stand upright and evenly, around a closed one without a gap, and face as they are told") {
    val lanterns = track.places(every = 25, aside = 7)
    assert(lanterns.size == Math.round(track.length / 25).toInt)
    val at = (0 until lanterns.size).map(i => metresAlong(lanterns(i).pose.origin)).sorted
    assert((at :+ (at.head + track.length)).sliding(2).forall(pair => Math.abs(pair(1) - pair(0) - track.length / lanterns.size) < 0.5))
    assert((0 until lanterns.size).forall(i => lanterns(i).pose.axisY.y > 1 - 1e-12))
    val back = track.places(every = 25, aside = 7, yaw = Math.PI)
    assert((lanterns(3).pose.axisZ + back(3).pose.axisZ).norm < 1e-9)

    assert(track.places(every = 10, from = 20, to = 60).size == 5)
    assert(track.places(every = 10, from = track.length - 20, to = 20).size == 5)
    val open = Land(hills).withRoads(Road.dirt(Array(Pga3dPoint(0, 0, 0), Pga3dPoint(100, 0, 0)))).roadLines(0)
    assert(open.places(every = 25).size == 5 && open.places(every = 30).size == 4)
  }

  test("a kerb lies on the edge of a leaning road, a rail as high over the land as its outline says") {
    Using.resource(Arena.ofShared()) { memory =>
      given Arena = memory
      val kerb = track.swept("kerb", steel, from = 40, to = 90, aside = 5)(RoadOutline.kerb*)
      val tops = corners(kerb).filter(point => Math.abs(point.y - land.height(point.x, point.z)) < 0.12)
      assert(tops.size > corners(kerb).size / 2)
      assert(tops.forall(point => Math.abs(asideOf(point) - 5) < 0.45 && metresAlong(point) > 39.5 && metresAlong(point) < 90.5))

      for (point <- corners(track.swept("rail", steel, aside = 7)(RoadOutline.rail*))) {
        val over = point.y - land.height(point.x, point.z)
        assert(over > 0.4 && over < 0.8, s"$over m")
      }
    }
  }

  test("what is swept is in pieces that meet without a gap, its picture goes on from one to the next, and it may go over the beginning of a closed road") {
    Using.resource(Arena.ofShared()) { memory =>
      given Arena = memory
      val wall = track.swept("wall", steel, from = track.length - 160, to = 170, aside = -7)(RoadOutline.wall*)
      assert(wall.root.parts.size == 3)
      for (Seq(near, far) <- wall.root.parts.map(_.mesh).sliding(2)) {
        val ends = (0 until near.positions.size).map(i => near.positions(i) -> near.surface.v(i))
        val shared = (0 until far.positions.size).count(i => ends.exists((point, v) => (point - far.positions(i)).norm < 1e-9 && Math.abs(v - far.surface.v(i)) < 1e-3))
        assert(shared >= RoadOutline.wall.size)
      }
      val lengths = (0 until wall.root.parts.last.mesh.positions.size).map(wall.root.parts.last.mesh.surface.v)
      assert(Math.abs(lengths.max - 330) < 25)
      assert(corners(wall).forall(point => metresAlong(point) < 171 || metresAlong(point) > track.length - 161))
    }
  }

  test("a line over a meadow leaves the land alone and lies on it") {
    val meadow = Land(hills)
    val fence = meadow.line(Array(Pga3dPoint(0, 0, 0), Pga3dPoint(60, 0, 10), Pga3dPoint(90, 0, 70)))
    assert(meadow.roadLines.isEmpty)
    val posts = fence.places(every = 3)
    assert(posts.size > 40)
    for (i <- 0 until posts.size; at = posts(i).pose.origin) assert(Math.abs(at.y - meadow.height(at.x, at.z)) < 0.15)
  }

  test("what cannot stand along a road is refused with the reason") {
    def refusal(make: => Any): String = intercept[IllegalArgumentException](make).getMessage

    given Arena = Arena.global
    val open = Land(hills).withRoads(Road.dirt(Array(Pga3dPoint(0, 0, 0), Pga3dPoint(100, 0, 0)))).roadLines(0)
    assert(refusal(track.places(every = 0)).contains("things 0.0 m apart"))
    assert(refusal(open.swept("rail", steel, from = 60, to = 20)(RoadOutline.rail*)).contains("'rail' from 60.0 m to 20.0 m"))
    assert(refusal(open.places(every = 5, to = 200)).contains("of a road of 100.0 m"))
  }
}
