package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.FrameInput
import me.kright.prostor.examples.sounds.Gamepad
import me.kright.prostor.examples.town.*
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class TownDriveSuite extends AnyFunSuite {
  private val dt = 1.0 / 240
  private val house = Obstacle.box(Placement.at(0, 0, 36), width = 12, length = 12)

  test("a car drives by the street ahead, two lanes and the square, and touches nothing of the town") {
    val input = new FrameInput
    val (car, free) = (new SlidingCar(Town.obstacles, ground = Town.ground.height), new SlidingCar(ground = Town.ground.height))
    val way = ArraySeq((-6, 44), (-9, 98), (-84, 92), (-98, 9), (-46, 4), (-10, 0)).map((x, z) => Pga3dPoint(x, 0, z))
    val driver = new TownDriver(input, way, speed = 9)
    var seconds = 0.0
    while (!driver.isThere && seconds < 120) {
      driver.step(car.pose(1), car.velocity)
      for (one <- Seq(car, free)) one.step(DriverControls.byKeys(input), dt)
      seconds += dt
    }
    assert(driver.isThere, s"${driver.reached} places")
    assert((car.pose(1).origin - free.pose(1).origin).norm < 1e-9)
  }

  test("the car that nobody drives goes round on the square for five minutes and touches nothing") {
    val (car, free, input) = (new SlidingCar(Town.obstacles), new SlidingCar, new FrameInput)
    for (_ <- 0 until 240 * 300; one <- Seq(car, free)) one.step(DriverControls.byKeys(input), dt)
    assert((car.pose(1).origin - free.pose(1).origin).norm < 1e-9)
  }

  test("a car climbs a kerb with its wheels, stands on the pavement as high as that is, and is not slowed") {
    val input = new FrameInput
    input.keys.set(GLFW_KEY_W, isDown = true)
    val kerb = 0.1
    val (car, free) = (new SlidingCar(ground = (_, z) => if (z > 10) kerb else 0), new SlidingCar)
    val pitches = for (_ <- 0 until 960) yield {
      for (one <- Seq(car, free)) one.step(DriverControls.byKeys(input), dt)
      Placement.id.copy(pose = car.pose(1)).angles.pitch
    }
    assert(pitches.max > 0.01 && pitches.max < 0.05 && Math.abs(pitches.last) < 1e-3)
    assert(Math.abs(car.pose(1).origin.y - kerb) < 1e-3 && Math.abs(car.pose(1).origin.z - free.pose(1).origin.z) < 1e-9)
  }

  /** a car that is driven on for some seconds, and the greatest depth in the obstacle */
  private def driven(obstacle: Obstacle, seconds: Double, keys: Int*): (car: SlidingCar, depth: Double) = {
    val car = new SlidingCar(ArraySeq(obstacle))
    val input = new FrameInput
    keys.foreach(input.keys.set(_, isDown = true))
    val depths = for (_ <- 0 until (seconds / dt).toInt) yield {
      car.step(DriverControls.byKeys(input), dt)
      val pose = car.pose(1)
      ArraySeq(1.0, 0.0, -1.1).map(along => obstacle.wayOut(pose.origin + pose.axisZ * along + Pga3dVector(0, 0.5, 0), 0.87).norm).max
    }
    (car, depths.max)
  }

  test("a car that is driven at a house stops at its wall, and goes back from it") {
    val (car, depth) = driven(house, 6, GLFW_KEY_W)
    val nose = car.pose(1).origin.z + Roadster.box.max.z
    assert(Math.abs(nose - 30) < 0.1 && car.velocity.norm < 0.5 && depth < 0.05, s"$nose ${car.velocity} $depth")

    val input = new FrameInput
    input.keys.set(GLFW_KEY_S, isDown = true)
    for (_ <- 0 until 480) car.step(DriverControls.byKeys(input), dt)
    assert(car.pose(1).origin.z + Roadster.box.max.z < 28)
  }

  test("along a wall that it meets at a small angle a car slides on, slower and turned along it") {
    val wall = Obstacle.box(Placement.at(3, 0, 20, yaw = 0.2) * Placement.at(5, 0, 0), width = 10, length = 60)
    val (car, depth) = driven(wall, 5, GLFW_KEY_W)
    val free = driven(Obstacle.post(Placement.at(1000, 0, 0), 1), 5, GLFW_KEY_W).car
    assert(car.velocity.norm > 2 && car.velocity.norm < 0.95 * free.velocity.norm && depth < 0.05, s"${car.velocity} ${free.velocity} $depth")
  }

  test("a post before one end of the bumper turns the car, one before its middle stops it") {
    def after(x: Double): SlidingCar = driven(Obstacle.post(Placement.at(x, 0, 15), 0.2), 3, GLFW_KEY_W).car

    assert(after(0).velocity.norm < 1 && after(0).pose(1).axisZ.z > 0.999)
    val (left, right) = (after(0.7).pose(1).axisZ, after(-0.7).pose(1).axisZ)
    assert(Math.abs(left.x) > 0.1 && Math.abs(left.x + right.x) < 1e-6)
    assert(after(3).pose(1).origin.z > 20, "beside it")
  }

  test("a hit gives a car no speed that it had not, wherever it comes from") {
    val car = new SlidingCar(ArraySeq(Obstacle.box(Placement.at(9, 0, 0), 8, 8), Obstacle.post(Placement.at(-9, 0, 6), 0.2)))
    val input = new FrameInput
    val random = new scala.util.Random(5)
    val keys = Seq(GLFW_KEY_W, GLFW_KEY_S, GLFW_KEY_A, GLFW_KEY_D)
    var before = 0.0
    for (i <- 0 until 240 * 120) {
      if (i % 120 == 0) keys.foreach(input.keys.set(_, isDown = random.nextBoolean()))
      car.step(DriverControls.byKeys(input), dt)
      assert(car.velocity.norm < before + 0.1 && car.pose(1).origin.toVectorUnsafe.norm < 1e4)
      before = car.velocity.norm
    }
  }

  test("the camera behind a car stays before the wall that is between them") {
    val camera = new CarCamera(obstacles = ArraySeq(Obstacle.box(Placement.at(0, 0, -7), width = 20, length = 6)))
    val input = new FrameInput
    for (_ <- 0 until 60) camera.turn(input, new Gamepad, Placement.id.pose, dt = 1.0 / 60)
    val eye = camera.pose(Placement.id.pose, Placement.id.pose).origin
    assert(eye.z > -4 && eye.z < -2, eye)
  }
}
