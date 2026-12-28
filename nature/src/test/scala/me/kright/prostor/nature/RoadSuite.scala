package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint
import scala.collection.immutable.ArraySeq
import org.scalatest.funsuite.AnyFunSuite

class RoadSuite extends AnyFunSuite {
  private val hills = Lands.hills(high = 40, seed = 5)
  private val bends = Array(Pga3dPoint(-400, 0, 0), Pga3dPoint(-150, 0, 80), Pga3dPoint(100, 0, -60), Pga3dPoint(400, 0, 20))

  /** to the left of who goes along, level */
  private def beside(line: RoadLine, along: Double, aside: Double): (Double, Double) = {
    val (from, to) = (line.point(along - 0.5), line.point(along + 0.5))
    val (dx, dz) = (to.x - from.x, to.z - from.z)
    val far = Math.hypot(dx, dz)
    val middle = line.point(along)
    (middle.x + dz / far * aside, middle.z - dx / far * aside)
  }

  test("a road goes through its points, and its places are found by metres along it") {
    val line = Land(hills).withRoads(Road.dirt(bends)).roadLines(0)
    for (point <- bends) {
      val place = line.nearest(point.x, point.z)
      assert(place >= 0 && Math.abs(line.aside(point.x, point.z, place)) < 1e-7)
    }
    for (along <- 0 to line.length.toInt by 7) {
      val middle = line.point(along)
      assert(Math.abs(line.metresTo(line.nearest(middle.x, middle.z)) - along) < 0.01)
    }
    assert(line.nearest(0, 5000) == -1 && line.nearest(1e7, 0) == -1)
  }

  test("a tight bend has no corners") {
    val radius = 25.0
    val circle = Array.tabulate(16)(i => Pga3dPoint(radius * Math.cos(i * Math.PI / 8), 0, radius * Math.sin(i * Math.PI / 8)))
    val line = Land(hills).withRoads(Road.asphalt(circle, isClosed = true)).roadLines(0)
    for (i <- 0 until 1000; angle = i * Math.PI / 500; far <- Seq(-3.2, 0.0, 3.2)) {
      val (x, z) = ((radius + far) * Math.cos(angle), (radius + far) * Math.sin(angle))
      val found = Math.abs(line.aside(x, z, line.nearest(x, z)))
      assert(Math.abs(found - Math.abs(far)) < 0.04, s"$found m for $far at $angle")
    }
  }

  test("across a road the land is level but for its ruts, and has a camber on asphalt") {
    for (road <- Seq(Road.dirt(bends), Road.asphalt(bends), Road.path(bends))) {
      val land = Land(hills).withRoads(road)
      val line = land.roadLines(0)
      for (along <- 20 until line.length.toInt - 20 by 13) {
        val middle = line.point(along).y
        for (i <- -5 to 5; share = 0.19 * i) {
          val (x, z) = beside(line, along, share * road.width / 2)
          val over = land.height(x, z) - middle
          if (road.isPaved) assert(Math.abs(over - 0.06 * (1 - share * share)) < 0.02) else assert(over < 0.02 && over > -0.08, s"$over m at $along, $share")
        }
      }
    }
    val dirt = Land(hills).withRoads(Road.dirt(bends))
    val (x, z) = beside(dirt.roadLines(0), 200, RoadLine.rut)
    assert(Math.abs(dirt.height(x, z) - dirt.roadLines(0).point(200).y + 0.05) < 0.02)
  }

  test("beside a road the land comes back to its own within the bank, and is not touched beyond it") {
    val land = Land(hills).withRoads(Road.asphalt(bends, bank = 20))
    val line = land.roadLines(0)
    for (along <- 30 until line.length.toInt - 30 by 11; side <- Seq(-1, 1)) {
      val (x, z) = beside(line, along, side * (3.5 + 0.7 + 20.1))
      val place = line.nearest(x, z)
      if (place < 0 || Math.abs(line.aside(x, z, place)) > 3.5 + 0.7 + 20) assert(land.height(x, z) == hills(x, z))
      val steps = for (i <- 0 to 60; (x, z) = beside(line, along, side * i * 0.4)) yield land.height(x, z)
      for (Seq(near, far) <- steps.sliding(2)) assert(Math.abs(near - far) < 0.8)
    }
  }

  test("a road is smoother than the hills it goes over") {
    val line = Land(hills).withRoads(Road.dirt(Array(Pga3dPoint(-900, 0, 0), Pga3dPoint(900, 0, 0)))).roadLines(0)

    def bumps(height: Double => Double): Double = (20 until 1780).map(i => Math.abs(height(i - 10) - 2 * height(i) + height(i + 10))).sum

    assert(bumps(line.point(_).y) < 0.5 * bumps(along => hills(along - 900, 0)))
  }

  test("a closed road has no seam") {
    val land = Land(hills).withRoads(Road.dirt(Array(Pga3dPoint(200, 0, 0), Pga3dPoint(0, 0, 200), Pga3dPoint(-200, 0, 0), Pga3dPoint(0, 0, -200)), isClosed = true))
    val line = land.roadLines(0)
    val (end, start) = (line.point(line.length - 1e-6), line.point(0))
    assert((end - start).norm < 1e-3)
    assert(Math.abs(land.height(200.3, 0.2) - land.height(200.3, -0.2)) < 0.03)
  }

  test("a later road is levelled to an earlier one and lies on top of it") {
    val land = Land(hills).withRoads(Road.asphalt(Array(Pga3dPoint(-300, 0, 0), Pga3dPoint(300, 0, 0))), Road.dirt(Array(Pga3dPoint(0, 0, -300), Pga3dPoint(0, 0, 300))))
    val earlier = Land(hills).withRoads(Road.asphalt(Array(Pga3dPoint(-300, 0, 0), Pga3dPoint(300, 0, 0))))
    val point = new LandPoint
    land.at(0, 0, point)
    assert(point.kind == GroundKind.Dirt && Math.abs(point.height - earlier.height(0, 0)) < 0.12)
    for (z <- -30 to 30; Seq(near, far) = Seq(0.5 * z, 0.5 * z + 0.5).map(land.height(0, _))) assert(Math.abs(near - far) < 0.15, s"a step at ${0.5 * z}")
    land.at(20, 0, point)
    assert(point.kind == GroundKind.Asphalt)
  }

  test("a point beside a road knows how far its edge is, and crowns keep off it") {
    val land = Land((_, _) => 50, cover = (_, _) => 1).withRoads(Road.dirt(Array(Pga3dPoint(-100, 0, 0), Pga3dPoint(100, 0, 0)), width = 4))
    val point = new LandPoint
    for ((z, fromRoad) <- Seq(0.0 -> -2.0, 1.5 -> -0.5, 5.0 -> 3.0, -8.0 -> 6.0)) {
      land.at(10, z, point)
      assert(Math.abs(point.fromRoad - fromRoad) < 1e-8)
    }
    land.at(10, 3, point)
    assert(point.cover == 0)
    land.at(10, 20, point)
    assert(point.cover == 1)
  }

  test("what is no road is refused with the reason") {
    def refusal(make: => Any): String = intercept[IllegalArgumentException](make).getMessage

    assert(refusal(Road.dirt(Array(Pga3dPoint(1, 0, 1)))).contains("through 1 places"))
    assert(refusal(Road.dirt(Array(Pga3dPoint(1, 0, 1), Pga3dPoint(1, 7, 1)), autoHeight = false)).contains("through 1 places"))
    assert(refusal(Road.dirt(Array(Pga3dPoint(1, 0, 1), Pga3dPoint(1, 0, 1), Pga3dPoint(2, 0, 2)))).contains("twice in a row"))
    assert(refusal(Road.dirt(Array(Pga3dPoint(1, 0, 1), Pga3dPoint(5, 0, 1)), isClosed = true)).contains("three for a closed one"))
    assert(refusal(Road.asphalt(bends, tilt = RoadTilt.ofPoints(0, 0.1))).contains("a tilt at 2 points of a road through 4"))
    assert(refusal(Road.asphalt(bends, tilt = RoadTilt.forSpeed(30, most = 1.2))).contains("0.8 is the end"))
    assert(refusal(Road.asphalt(Array(Pga3dPoint(1, 0, 1), Pga3dPoint(5, 0, 1)), width = 70)).contains("60.0 at most"))
  }

  /** of each step along a road */
  private def grades(line: RoadLine, step: Double): IndexedSeq[Double] =
    for (i <- 0 until (line.length / step).toInt - 1) yield (line.point((i + 1) * step).y - line.point(i * step).y) / step

  test("by itself a road takes no notice of the heights of its points") {
    val level = Land(hills).withRoads(Road.dirt(bends))
    val high = Land(hills).withRoads(Road.dirt(bends.map(_.copy(y = 500))))
    for (x <- -420 to 420 by 7; z <- -100 to 100 by 7) assert(level.height(x, z) == high.height(x, z))
  }

  test("a road keeps its points when the array it was made of changes") {
    val points = bends.clone()
    val road = Road.dirt(points)
    points(1) = Pga3dPoint(0, 0, 0)
    assert(road == Road.dirt(bends) && road != Road.dirt(points))
  }

  test("a road with heights of its own goes through them, over land and under it, and the land with it") {
    val points = Array(Pga3dPoint(-400, 30, 0), Pga3dPoint(-150, 22, 80), Pga3dPoint(-60, 41, 30), Pga3dPoint(100, 12, -60), Pga3dPoint(400, 12, 20))
    for (isClosed <- Seq(false, true)) {
      val land = Land(hills, water = 15).withRoads(Road.asphalt(points, autoHeight = false, isClosed = isClosed))
      for (point <- points) assert(Math.abs(land.height(point.x, point.z) - 0.06 - point.y) < 1e-6)
    }
  }

  test("between two given heights a road is never higher or lower than both, with near points beside far ones too") {
    val points = Array(Pga3dPoint(0, 5, 0), Pga3dPoint(40, 5, 0), Pga3dPoint(50, 9, 0), Pga3dPoint(95, 9, 10), Pga3dPoint(107, 3, 12), Pga3dPoint(125, 20, 20), Pga3dPoint(200, 21, 0), Pga3dPoint(220, 60, 70))
    for (isClosed <- Seq(false, true)) {
      val line = Land(hills).withRoads(Road.dirt(points, autoHeight = false, isClosed = isClosed)).roadLines(0)
      val at = points.map(point => line.metresTo(line.nearest(point.x, point.z)))
      assert(at.sliding(2).forall(pair => pair(0) < pair(1)))
      val ends = if (isClosed) (points :+ points.head).zip(at :+ line.length) else points.zip(at)
      for (Array((from, start), (to, end)) <- ends.sliding(2); i <- 0 to 100) {
        val height = line.point(Math.min(start + (end - start) * i / 100, line.length)).y
        assert(height > Math.min(from.y, to.y) - 1e-6 && height < Math.max(from.y, to.y) + 1e-6, s"$height m from ${from.y} to ${to.y}")
      }
    }
  }

  private def level(points: Array[(Double, Double)]): Array[Pga3dPoint] = points.map((x, z) => Pga3dPoint(x, 0, z))

  private def lineOf(points: (Double, Double)*): RoadLine = Land((_, _) => 0).withRoads(Road.dirt(level(points.toArray))).roadLines(0)

  /** 24 m from one turn to the next */
  private val serpentine = Array.tabulate(8)(i => (if (i % 4 == 0 || i % 4 == 3) 0.0 else 150.0, i / 2 * 24.0))

  test("the curvature has no steps: at 20 m/s the push to the side changes by less than 0.3 m/s² in 2 m, and by less than a tenth of all in a serpentine") {
    val ring = Array(230.0 -> 268.0, 0.0 -> 262.0, -250.0 -> 600.0, -745.0 -> 160.0, 60.0 -> -430.0, 730.0 -> 20.0)

    def steps(line: RoadLine, metres: Double): Double = (0 until ((line.length - metres) / metres).toInt).map(i => Math.abs(1 / line.radius((i + 1) * metres) - 1 / line.radius(i * metres))).max

    val round = Land((_, _) => 0).withRoads(Road.asphalt(level(ring), isClosed = true)).roadLines(0)
    assert(400 * steps(round, 2) < 0.3 && (0 to round.length.toInt).map(i => Math.abs(round.radius(i))).min > 80)
    assert(steps(lineOf(serpentine*), 0.25) < 0.1 / 11)
  }

  test("points in one line give a straight piece, uneven ones too, and the bend after it does not reach there") {
    val line = lineOf(0.0 -> 0.0, 100.0 -> 0.0, 110.0 -> 0.0, 300.0 -> 0.0, 400.0 -> 80.0)
    for (along <- 0 to 108) assert(line.point(along).z == 0 && line.radius(along) == Double.PositiveInfinity)
    assert((0 to 100).forall(i => (lineOf(0.0 -> 0.0, 200.0 -> 0.0).point(2.0 * i) - Pga3dPoint(2.0 * i, 0, 0)).norm < 1e-9))
  }

  test("a road that turns back on itself makes a loop that a car can drive") {
    for (last <- Seq(0.0, 10.0, 180.0)) {
      val line = lineOf(0.0 -> 0.0, 100.0 -> 0.0, 200.0 -> 0.0, last -> 0.0)
      assert((0 to line.length.toInt).forall(along => Math.abs(line.radius(along)) > 5) && line.length < 700, s"${line.length} m")
    }
  }

  test("a moved point moves two pieces to each side of it and no more") {
    val points = Array.tabulate(9)(i => 100.0 * i -> 30 * Math.sin(2.0 * i))
    val moved = points.clone()
    moved(4) = (420.0, 60.0)
    val (before, after) = (lineOf(points*), lineOf(moved*))
    for (i <- 0 until before.points.size; point = before.points(i) if point.x < 199 || point.x > 601)
      assert(Math.abs(after.aside(point.x, point.z, after.nearest(point.x, point.z))) < 1e-8)
  }

  test("a serpentine through two points at each turn does not leave them far, and does not meet itself") {
    val line = lineOf(serpentine*)
    assert((0 to line.length.toInt).forall { along =>
      val point = line.point(along)
      point.x > -10 && point.x < 160 && point.z > -10 && point.z < 82
    })
    for (along <- 0 until line.length.toInt; later <- along + 40 until line.length.toInt) assert((line.point(along) - line.point(later)).norm > 6)
  }

  test("half way between two turns that are nearer to each other than their banks the land has no step") {
    val land = Land((_, z) => z * Math.tan(Math.toRadians(14))).withRoads(Road.dirt(level(serpentine)))
    for (x <- 20 to 130 by 10) {
      val heights = (-40 to 480).map(i => land.height(x, 0.25 * i))
      // 8 m from edge to edge at the narrowest, and 7 m of height
      assert(heights.sliding(2).forall(pair => Math.abs(pair(0) - pair(1)) < 0.6), s"at $x")
    }
  }

  test("a road leans into its bends as its speed wants it, no more than is allowed, and the land with it") {
    val circle = level(Array.tabulate(12)(i => (100 * Math.sin(i * Math.PI / 6), 100 * Math.cos(i * Math.PI / 6))))
    for ((points, side) <- Seq(circle -> -1, circle.reverse -> 1); (speed, most, tangent) <- Seq((10.0, 0.3, 100 / 9.81 / 100), (30.0, 0.2, Math.tan(0.2)))) {
      val land = Land((_, _) => 20).withRoads(Road.asphalt(points, isClosed = true, tilt = RoadTilt.forSpeed(speed, most)))
      val line = land.roadLines(0)
      assert(Math.abs(line.radius(50) + side * 100) < 1 && Math.abs(line.tilt(50) - side * Math.atan(tangent)) < 0.003)
      val (left, right) = (beside(line, 50, 3.4), beside(line, 50, -3.4))
      assert(Math.abs(land.height(left._1, left._2) - land.height(right._1, right._2) - side * tangent * 6.8) < 0.03)
      val point = new LandPoint
      land.at(line.point(50).x, line.point(50).z, point)
      assert(Math.abs(point.normalY - Math.cos(line.tilt(50))) < 1e-3)
    }
  }

  test("a tilt that is given holds at its points and is evened between them, and the banks begin at the edges") {
    val land = Land((_, _) => 20).withRoads(Road.asphalt(level(Array(0.0 -> 0.0, 100.0 -> 0.0, 200.0 -> 0.0)), tilt = RoadTilt.ofPoints(0, 0.3, 0)))
    val line = land.roadLines(0)
    assert(line.tilt(0) == 0 && Math.abs(line.tilt(100) - 0.3) < 1e-6 && Math.abs(Math.tan(line.tilt(50)) - 0.5 * Math.tan(0.3)) < 1e-6)
    val heights = (-300 to 300).map(i => land.height(100, 0.1 * i))
    assert(heights.sliding(2).forall(pair => Math.abs(pair(0) - pair(1)) < 0.1 * 0.4) && heights.head == 20 && heights.last == 20)
    assert(Math.abs(heights.max - heights.min - 2 * (3.5 + 0.7) * Math.tan(0.3)) < 0.02)
  }

  test("beyond the end of a tilted road the land has no step") {
    val land = Land((_, _) => 20).withRoads(Road.asphalt(level(Array(0.0 -> 0.0, 100.0 -> 0.0)), width = 30, tilt = RoadTilt.ofPoints(0.2, 0.2)))
    for (x <- 95 to 140; z <- -300 to 300) assert(Math.abs(land.height(x, 0.1 * z) - land.height(x, 0.1 * z + 0.1)) < 0.05, s"at $x, ${0.1 * z}")
  }

  test("a road that crosses an earlier one takes its height and its plane, without a step before it") {
    val climbing = Road.asphalt(Array(Pga3dPoint(-300, 0, 0), Pga3dPoint(0, 30, 0), Pga3dPoint(300, 60, 0)), autoHeight = false)
    val alone = Land((_, _) => 10).withRoads(climbing)
    val land = alone.withRoads(Road.dirt(level(Array(0.0 -> -300.0, 0.0 -> 300.0))))
    for (x <- Seq(-2.0, 0.0, 2.0); z <- Seq(-3.0, 0.0, 3.0)) assert(Math.abs(land.height(x, z) - alone.height(x, z)) < 0.08)
    for (x <- Seq(-2.0, 2.0); i <- -400 to 400) assert(Math.abs(land.height(x, 0.25 * i) - land.height(x, 0.25 * i + 0.25)) < 0.25 * 0.6, s"at ${0.25 * i}")
  }

  test("a road by itself has banks no steeper than earth lies where it cuts through a crest") {
    val ridge = Land((x, _) => 24 * Math.exp(-x * x / 400)).withRoads(Road.asphalt(level(Array(-300.0 -> 0.0, 300.0 -> 0.0)), bank = 12))
    assert(ridge.wild(0, 0) - ridge.height(0, 0) > 10)
    val heights = (0 to 1200).map(i => ridge.height(0, 0.1 * i))
    val steepest = heights.sliding(2).map(pair => Math.abs(pair(0) - pair(1)) / 0.1).max
    assert(steepest < 0.6 && heights.last == 24, s"$steepest, ${ridge.height(0, 0)}")
  }

  test("a road tells how it climbs and bends") {
    val line = Land(hills).withRoads(Road.dirt(bends)).roadLines(0)
    for (along <- 10 until line.length.toInt - 10 by 7) {
      val rise = (line.point(along + 2).y - line.point(along - 2).y) / 4
      assert(Math.abs(line.grade(along) - rise) < 0.005)
    }
    val circle = level(Array.tabulate(16)(i => (40 * Math.sin(i * Math.PI / 8), 40 * Math.cos(i * Math.PI / 8))))
    val round = Land(hills).withRoads(Road.dirt(circle, isClosed = true)).roadLines(0)
    assert((0 until 250).forall(along => Math.abs(Math.abs(round.radius(along)) - 40) < 0.5))
  }

  test("points near each other beside far ones do not turn a line back") {
    for (near <- Seq(2.0, 15.0); aside <- Seq(0.0, 1.0)) {
      val points = Land(hills).withRoads(Road.dirt(Array(Pga3dPoint(0, 0, 0), Pga3dPoint(200, 1, 0), Pga3dPoint(200 + near, 2, aside), Pga3dPoint(400 + near, 3, 0)), autoHeight = false)).roadLines(0).points
      for (i <- 1 until points.size) assert(points(i).x > points(i - 1).x)
    }
  }

  test("the line on the map is the same with heights of its own") {
    val (own, auto) = (Land(hills).withRoads(Road.dirt(bends, autoHeight = false)).roadLines(0), Land(hills).withRoads(Road.dirt(bends)).roadLines(0))
    assert(own.points.size == auto.points.size && (0 until own.points.size).forall(i => own.points(i).copy(y = 0) == auto.points(i).copy(y = 0)))
  }

  test("a crest stays as high as it was given, its grade changes without a break, and a long climb is straight") {
    val points = Array(Pga3dPoint(0, 10, 0), Pga3dPoint(200, 10, 0), Pga3dPoint(400, 22, 0), Pga3dPoint(600, 10, 0), Pga3dPoint(800, 10, 0))
    val line = Land(hills).withRoads(Road.asphalt(points, autoHeight = false)).roadLines(0)
    assert((0 to 800).map(line.point(_).y).max == line.point(400).y && line.point(400).y == 22)
    val steps = grades(line, step = 2)
    assert(steps.sliding(2).forall(pair => Math.abs(pair(0) - pair(1)) < 2 / 270.0))
    assert(steps.slice(115, 185).forall(grade => Math.abs(grade - steps(150)) < 1e-9) && steps(150) < 1.12 * 0.06)
  }

  test("a closed road with heights of its own has no seam and no break of its grade") {
    val points = Array.tabulate(12)(i => Pga3dPoint(200 * Math.cos(i * Math.PI / 6), 20 + 6 * Math.sin(i * Math.PI / 6), 200 * Math.sin(i * Math.PI / 6)))
    val line = Land(hills).withRoads(Road.asphalt(points, autoHeight = false, isClosed = true)).roadLines(0)
    assert((line.point(line.length) - line.point(0)).norm < 1e-9)
    val before = (line.point(line.length).y - line.point(line.length - 2).y) / 2
    val after = (line.point(2).y - line.point(0).y) / 2
    assert(before > 0.02 && Math.abs(before - after) < 0.003)
  }

  test("a bank gets wider with the height of a road over the land or under it, and no steeper than 1 to 2") {
    for (high <- Seq(-20.0, -3.0, 3.0, 20.0)) {
      val land = Land((_, _) => 50).withRoads(Road.asphalt(Array(Pga3dPoint(-300, 50 + high, 0), Pga3dPoint(300, 50 + high, 0)), autoHeight = false, bank = 10))
      val slopes = for (i <- 42 to 900) yield Math.abs(land.height(0, 0.1 * i + 0.1) - land.height(0, 0.1 * i)) / 0.1
      val end = 3.5 + 0.7 + Math.max(10, 3 * Math.abs(high))
      assert(slopes.max < 0.501 && land.height(0, end + 0.01) == 50 && land.height(0, end - 1) != 50, s"${slopes.max} for $high m")
    }
  }

  test("beside a road with heights of its own the land has no step, on hills too") {
    val points = bends.zip(Array(40.0, 5.0, 45.0, 20.0)).map((point, height) => point.copy(y = height))
    val land = Land(hills).withRoads(Road.asphalt(points, autoHeight = false))
    val line = land.roadLines(0)
    for (along <- 30 until line.length.toInt - 30 by 11; side <- Seq(-1, 1)) {
      val steps = for (i <- 0 to 600; (x, z) = beside(line, along, side * i * 0.2)) yield land.height(x, z)
      for (Seq(near, far) <- steps.sliding(2)) assert(Math.abs(near - far) < 0.3, s"at $along m")
    }
  }

  test("a road with heights of its own keeps them over a bridge and across an earlier road") {
    val valley = Land((x, _) => -20 * Math.exp(-x * x / 400))
    val land = valley.withRoads(Road.dirt(Array(Pga3dPoint(-100, 0, -200), Pga3dPoint(-100, 0, 200))),
      Road.asphalt(Array(Pga3dPoint(-200, 1, 0), Pga3dPoint(0, 5, 0), Pga3dPoint(200, 1, 0)), autoHeight = false, bridges = ArraySeq(Bridge(Pga3dPoint(-30, 0, 0), Pga3dPoint(30, 0, 0)))))
    assert(land.height(0, 0) == valley.height(0, 0) && land.roadLines(1).point(200).y == 5)
    assert(land.height(-100, 0) > 2.9)
    for (z <- -200 to 200; Seq(near, far) = Seq(0.25 * z, 0.25 * z + 0.25).map(land.height(-100, _))) assert(Math.abs(near - far) < 0.17, s"a step at ${0.25 * z}")
  }
}
