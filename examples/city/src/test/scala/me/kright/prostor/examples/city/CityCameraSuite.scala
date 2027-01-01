package me.kright.prostor.examples.city

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.FrameInput
import me.kright.prostor.model.HeightMap
import me.kright.prostor.region.*
import me.kright.prostor.scenery.{MadeCity, SceneryLand}
import org.lwjgl.glfw.GLFW.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class CityCameraSuite extends AnyFunSuite {
  private val dry = MadeCity(side = 1000, housesInCell = 60)
  /** the same with a river 100 m wide along z */
  private val city = {
    val ground = HeightMap.around(half = 1000, cell = 10)((x, z) => dry.heights.bed(x, z) - (if (Math.abs(x - 60) < 50) 10 else 0))
    val water = HeightMap.around(half = 1000, cell = 10)((x, z) => if (Math.abs(x - 60) < 50) 95 else 0)
    val heights = new GridHeights(ground, water, Double.NegativeInfinity)
    val river = RegionWater(5 * 4 + 1, GroundShape.rectangle(10, -1000, 110, 1000), WaterKind.River)
    new RegionOfCells("with a river", dry.cells, heights)({ square =>
      val cell = dry.cell(square)
      val here = GroundShape.of(river.shape.toJts.intersection(GroundShape.of(square).toJts).nn)
      def isDry(street: Street): Boolean = !street.line.toJts.intersects(river.shape.toJts)
      cell.copy(heights = heights, streets = cell.streets.filter(isDry), waters = here.map(shape => river.copy(shape = shape)))
    })
  }
  private val overRiver = CityEye.looking(Pga3dPoint(60, 400, 10), Pga3dPoint(60, 100, 0))

  private final class Hand(start: CityEye, city: Region = city) {
    val camera = new CityCamera(start)
    val ground = new RegionGround(city, executor = null)
    camera.pavements = new PavementFinder(ground, _.run())
    private val input = new FrameInput

    def hold(key: Int, seconds: Double): Unit = {
      input.keys.set(key, isDown = true)
      pass(seconds)
      input.keys.set(key, isDown = false)
    }

    def pass(seconds: Double): Unit = for (_ <- 0 until (seconds * 60).toInt) {
      camera.follow(input, SceneryLand.of(city), before = null, width = 1600, height = 900, dt = 1 / 60.0)
      input.keys.begin()
    }
  }

  test("who comes down over a river stands on a street beside it and looks ahead, though the key is held for some frames") {
    val hand = new Hand(overRiver)
    hand.hold(GLFW_KEY_G, seconds = 0.1)
    assert(hand.camera.eye.place.y > 300)
    hand.pass(5)
    val place = hand.camera.eye.place
    assert(hand.camera.isWalking && Math.abs(hand.camera.eye.pitch) < 1e-9)
    assert(Math.abs(place.x - 60) > 45 && Math.abs(place.x - 60) < 70, place)
    assert(Math.abs(place.y - city.heights.bed(place.x, place.z) - 1.7) < 0.1)
  }

  /** where one stands after the key, who looked down at it from the south, to the north and somewhat aside */
  private def down(x: Double, z: Double, city: Region = dry): CityEye = {
    val hand = new Hand(CityEye.looking(Pga3dPoint(x + 60, 300, z + 200), Pga3dPoint(x, SceneryLand.of(city).surface(x, z), z)), city)
    hand.hold(GLFW_KEY_G, seconds = 0.1)
    hand.pass(5)
    hand.camera.eye
  }

  test("who comes down among houses stands on the pavement of the nearest street and looks along it, the way he looked before") {
    for (x <- 20 to 100 by 10; z <- Seq(-340, -190, 160, 300)) {
      val eye = down(x, z)
      // streets go every 125 m, the first of a cell is 12 m wide, others 7
      def aside(metres: Double): Double = {
        val street = Math.rint(metres / 125).toInt
        Math.abs(metres - street * 125) - (if (street % 4 == 0) 7.6 else 5.1)
      }
      val (alongZ, alongX) = (Math.abs(aside(eye.place.x)) < 0.01, Math.abs(aside(eye.place.z)) < 0.01)
      assert(alongZ && Math.abs(eye.forward.x) < 1e-6 && eye.forward.z < 0 || alongX && Math.abs(eye.forward.z) < 1e-6, s"$x $z: $eye")
      assert(Math.hypot(eye.place.x - x, eye.place.z - z) < 90, s"$x $z: $eye")
    }
  }

  test("who comes down on a square stays where he looked") {
    val square = RegionArea(5 * 4 + 1, GroundShape.rectangle(0, 0, 500, 500), AreaKind.Square, 250_000)
    val paved = new RegionOfCells("a square", dry.cells, dry.heights)(cell => dry.cell(cell).copy(buildings = ArraySeq.empty, areas = ArraySeq(square)))
    val eye = down(60, 70, paved)
    assert(Math.hypot(eye.place.x - 60, eye.place.z - 70) < 3 && Math.abs(eye.forward.x / eye.forward.z - 0.3) < 0.02)
  }

  test("again the same key goes up") {
    val hand = new Hand(overRiver)
    hand.hold(GLFW_KEY_G, seconds = 0.1)
    hand.pass(5)
    hand.hold(GLFW_KEY_G, seconds = 0.1)
    hand.pass(5)
    assert(!hand.camera.isWalking && hand.camera.eye.place.y > 200)
  }

  test("who walks comes neither into a house nor into water, whichever way he goes") {
    for (yaw <- 0 until 12) {
      val hand = new Hand(overRiver.copy(yaw = yaw * Math.PI / 6))
      hand.hold(GLFW_KEY_G, seconds = 0.1)
      hand.pass(5)
      for (_ <- 0 until 20) {
        hand.hold(GLFW_KEY_W, seconds = 1)
        val place = hand.camera.eye.place
        val feet = place - CityCamera.upright
        val told = new RegionPoint
        hand.ground.floorAt(feet.x, feet.y, feet.z, told)
        assert((hand.ground.push(feet, 0.4) eq feet) && told.water < 0.5, s"$place on the way $yaw")
      }
    }
  }
}
