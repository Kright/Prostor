package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.geom.Pga3dOBB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.FrameInput
import me.kright.prostor.examples.street.{HouseKind, Square, Street, StreetModels}
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class TownSuite extends AnyFunSuite {
  private val dt = 1.0 / 240

  test("the street begins and ends in the middle of a side of the square and looks out of it and into it") {
    val (out, back) = (Town.pieces.head.start.pose, Town.pieces.last.at(Town.pieces.last.length).pose)
    assert((out.origin - Pga3dPoint(0, 0, Square.side / 2)).norm < 1e-9 && out.axisZ.z > 0.999)
    assert((back.origin - Pga3dPoint(-Square.side / 2, 0, 0)).norm < 1e-9 && back.axisZ.x > 0.999)
  }

  test("no house of the town stands in another one, on the road or on a pavement") {
    val foot = StreetModels.plinth(HouseKind.windows)
    val houses = Town.roadside.houses.flatten.map(place => place.pose.sandwich(Pga3dOBB(foot)))
    assert(houses.size > 40)
    for (i <- houses.indices; k <- 0 until i) assert(!houses(i).intersects(houses(k)), s"${houses(i).center} ${houses(k).center}")
    for (piece <- Town.pieces; i <- 0 to (2 * piece.length).toInt; along = i / 2.0; aside <- Seq(-7, -3.5, 0, 3.5, 7)) {
      val place = piece.at(along)(Pga3dPoint(aside, 0.3, 0))
      assert(houses.forall(!_.contains(place)), place)
    }
  }

  test("the street is driven from the square to the square, and nothing of the town is touched") {
    val input = new FrameInput
    val (car, free) = (new SlidingCar(Town.obstacles), new SlidingCar)
    val driver = new TownDriver(input, speed = 9)
    var seconds = 0.0
    while (!driver.isThere && seconds < 90) {
      driver.step(car.pose(1), car.velocity)
      for (one <- Seq(car, free)) one.step(input, dt)
      seconds += dt
    }
    assert(driver.isThere, s"${driver.metres} m")
    assert((car.pose(1).origin - free.pose(1).origin).norm < 1e-9)
  }

  /** a car that is driven on for some seconds, the poses of it, and the greatest depth in the obstacle */
  private def driven(obstacle: Obstacle, seconds: Double, keys: Int*): (car: SlidingCar, depth: Double) = {
    val car = new SlidingCar(ArraySeq(obstacle))
    val input = new FrameInput
    keys.foreach(input.keys.set(_, isDown = true))
    val depths = for (_ <- 0 until (seconds / dt).toInt) yield {
      car.step(input, dt)
      val pose = car.pose(1)
      ArraySeq(1.0, 0.0, -1.1).map(along => obstacle.wayOut(pose.origin + pose.axisZ * along + Pga3dVector(0, 0.5, 0), 0.87).norm).max
    }
    (car, depths.max)
  }

  test("a car that is driven at a house stops at its wall, and goes back from it") {
    val wall = Obstacle.house(Placement.at(0, 0, 30, yaw = Math.PI), StreetModels.plinth(HouseKind.windows))
    val (car, depth) = driven(wall, 6, GLFW_KEY_W)
    val nose = car.pose(1).origin.z + Roadster.box.max.z
    assert(Math.abs(nose - (30 - 0.06)) < 0.05 && car.velocity.norm < 0.5 && depth < 0.05, s"$nose ${car.velocity} $depth")

    val input = new FrameInput
    input.keys.set(GLFW_KEY_S, isDown = true)
    for (_ <- 0 until 480) car.step(input, dt)
    assert(car.pose(1).origin.z + Roadster.box.max.z < 28)
  }

  test("along a wall that it meets at a small angle a car slides on, slower and turned along it") {
    val wall = Obstacle.house(Placement.at(3, 0, 20, yaw = Math.PI / 2 + 0.2), StreetModels.plinth(windows = 20))
    val (car, depth) = driven(wall, 5, GLFW_KEY_W)
    val free = driven(Obstacle.post(Placement.at(1000, 0, 0), 1), 5, GLFW_KEY_W).car
    assert(car.velocity.norm > 2 && car.velocity.norm < 0.95 * free.velocity.norm && depth < 0.05)
  }

  test("a post before one end of the bumper turns the car, one before its middle stops it") {
    def after(x: Double): SlidingCar = driven(Obstacle.post(Placement.at(x, 0, 15), Street.lanternFoot), 3, GLFW_KEY_W).car

    assert(after(0).velocity.norm < 1 && after(0).pose(1).axisZ.z > 0.999)
    val (left, right) = (after(0.7).pose(1).axisZ, after(-0.7).pose(1).axisZ)
    assert(Math.abs(left.x) > 0.1 && Math.abs(left.x + right.x) < 1e-6)
    assert(after(3).pose(1).origin.z > 20, "beside it")
  }

  test("a hit gives a car no speed that it had not, wherever it comes from") {
    val house = Obstacle.house(Placement.at(0, 0, 0), StreetModels.plinth(HouseKind.windows))
    val car = new SlidingCar(ArraySeq(house, Obstacle.post(Placement.at(9, 0, 6), 0.2)))
    val input = new FrameInput
    val random = new scala.util.Random(5)
    val keys = Seq(GLFW_KEY_W, GLFW_KEY_S, GLFW_KEY_A, GLFW_KEY_D)
    var before = 0.0
    for (i <- 0 until 240 * 120) {
      if (i % 120 == 0) keys.foreach(input.keys.set(_, isDown = random.nextBoolean()))
      car.step(input, dt)
      assert(car.velocity.norm < before + 0.1 && car.pose(1).origin.toVectorUnsafe.norm < 1e4)
      before = car.velocity.norm
    }
  }
}
