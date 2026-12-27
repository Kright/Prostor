package me.kright.prostor.view

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.gametools.matrix.*
import me.kright.gametools.pga3d.geom.Pga3dViewMatrix4d
import me.kright.prostor.view.TestCameras.*
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

class CameraSuite extends AnyFunSuite {
  test("from the driver's seat of a car whose nose is +z: the left door, at +x, is in the left half of the picture, the sky at its top, " +
    "the bonnet ahead in the middle, below") {
    val driver = Camera(Pga3dMotor.id, fovY = 1.0, aspect = 1.6)
    val door = pictured(driver, Pga3dPoint(1, 0, 3))
    val sky = pictured(driver, Pga3dPoint(0, 1, 3))
    val bonnet = pictured(driver, Pga3dPoint(0, -0.5, 3))
    assert(door.x > 0 && door.x < 0.5 && door.y == 0.5)
    assert(sky.y > 0 && sky.y < 0.5 && sky.x == 0.5)
    assert(bonnet.y > 0.5 && bonnet.y < 1 && bonnet.x == 0.5)
    assert(driver.towards(0, 0).x > 0 && driver.towards(0, 0).y > 0)
  }

  test("a car that has turned left, its nose now at +x, sees what lies at +x in the middle and what lay ahead, at +z, on its right") {
    val turned = Camera(Pga3dMotor.id, fovY = 1.0, aspect = 1.6).copy(forward = Pga3dVector.x)
    assert(pictured(turned, Pga3dPoint(5, 0, 0)).x == 0.5)
    assert(pictured(turned, Pga3dPoint(5, 0, 1)).x > 0.5)
  }

  test("towards a corner or any other point leads to the place that toClip draws there, off the axis too, 100 km from zero") {
    val random = new Random(6)
    for (_ <- 0 until 2000) {
      val seen = camera(random, limit = 1e5)
      val origin = Pga3dPoint(Math.rint(seen.eye.x), Math.rint(seen.eye.y), Math.rint(seen.eye.z))
      for ((x, y) <- Seq((0.0, 0.0), (1.0, 0.0), (0.0, 1.0), (1.0, 1.0), (random.nextDouble(), random.nextDouble()))) {
        val distance = random.between(1.0, 1000.0)
        val found = pictured(seen, seen.eye + seen.towards(x, y) * distance, origin)
        assert(Math.abs(found.x - x) < 1e-9 && Math.abs(found.y - y) < 1e-9, s"$seen at $x, $y")
        assert(Math.abs(found.z - seen.near / distance) < 1e-9, s"the depth of $seen at $distance m")
      }
    }
  }

  test("toClip is the product of the matrices of pga3d bit for bit") {
    val random = new Random(12)
    for (_ <- 0 until 2000) {
      val seen = camera(random, limit = 1e5)
      val origin = Pga3dPoint(Math.rint(seen.eye.x), Math.rint(seen.eye.y), Math.rint(seen.eye.z))
      val expected = Pga3dViewMatrix4d.perspective(seen.window, seen.near) * Pga3dViewMatrix4d.view((seen.eye - origin).toPointUnsafe, seen.forward, seen.up)
      val found = seen.toClip(origin)
      for (row <- 0 until 4; column <- 0 until 4) {
        assert(java.lang.Double.doubleToRawLongBits(found(row, column)) == java.lang.Double.doubleToRawLongBits(expected(row, column)), s"$row, $column of $seen")
      }
    }
  }

  test("through a monitor the corners of the picture are the corners of the monitor, wherever the head is") {
    val random = new Random(7)
    for (_ <- 0 until 500) {
      val head = Pga3dPoint(0, 0, 0) + vector(random, 0.3)
      for (monitor <- monitors) {
        val seen = Camera.through(monitor, head)
        for ((x, y) <- Seq((0, 0), (1, 0), (0, 1), (1, 1))) {
          val corner = monitor.pointAt(2.0 * x - 1, 1 - 2.0 * y) - head
          assert((seen.towards(x, y).normalizedByNorm - corner.normalizedByNorm).norm < 1e-14, s"$x, $y of $monitor from $head")
        }
      }
    }
  }

  test("monitors that touch give one direction along the seam, with the head off their axes and the car anywhere within 100 km") {
    val random = new Random(8)
    var largest = 0.0
    for (_ <- 0 until 1000) {
      val car = Pga3dTranslator.addVector(vector(random, 1e5)).geometric(rotor(random))
      val head = car.sandwich(Pga3dPoint(0, 0, 0) + vector(random, 0.3)).toPointUnsafe
      val cameras = monitors.map(monitor => Camera.through(car.sandwich(monitor), head))
      for ((left, right) <- cameras.zip(cameras.tail); step <- 0 to 10) {
        val y = step / 10.0
        largest = Math.max(largest, (left.towards(1, y).normalizedByNorm - right.towards(0, y).normalizedByNorm).norm)
      }
    }
    val finestPixel = 1.2 / 2560 / 1.5
    info(s"the largest angle between two sides of a seam is $largest, ${largest / finestPixel} of a pixel")
    assert(largest < 1e-9)
  }

  test("from afar a thing at the distance is where it was and as large, and as large still before and behind it, half a pixel of 1000 in a picture's height off") {
    val random = new Random(14)
    for (_ <- 0 until 500) {
      val seen = camera(random, limit = 1e4)
      val distance = Math.exp(random.between(Math.log(0.1), Math.log(1000.0)))
      val afar = seen.fromAfar(distance)
      val (x, y) = (random.nextDouble(), random.nextDouble())
      val place = seen.eye + seen.towards(x, y) * distance
      val farther = random.between(-1.0, 1.0) * distance * seen.window.height

      def isAt(found: Pga3dPoint, error: Double): Boolean = Math.abs(found.x - x) < error && Math.abs(found.y - y) < error && found.z > 0 && found.z < 1

      assert(isAt(pictured(afar, place), 1e-7), s"$seen at $distance m")
      val window = seen.window
      val fromAxis = Math.max(1.0, Math.max(Math.max(-window.left, window.right) / window.width, Math.max(-window.bottom, window.top) / window.height) * 2) * window.height
      assert(isAt(pictured(afar, place + seen.axisForward * farther), 5e-4 * fromAxis), s"$seen at $distance m, $farther m behind it")
    }
  }

  test("the depth of a view from afar is 0 at far, and what is behind the eye is seen") {
    val seen = Camera(Pga3dMotor.id, fovY = 1.0, aspect = 1.6)
    val afar = seen.fromAfar(10)
    assert(Math.abs(pictured(afar, seen.eye + seen.axisForward * (10 + 2000)).z) < 1e-9)
    assert(Seq(-1990, 0, 10, 10.001, 100).map(z => pictured(afar, Pga3dPoint(0, 0, z)).z).sliding(2).forall(pair => pair(0) > pair(1)))
    assert(Math.abs((seen.eye - afar.eye).norm - afar.begins) < 1e-9)
  }

  test("depth is 1 at near and falls with every step away, to 0 at infinity") {
    val random = new Random(9)
    for (_ <- 0 until 100) {
      val seen = camera(random, limit = 1000)
      val depths = (0 to 60).map(i => pictured(seen, seen.eye + seen.towards(0.3, 0.6) * (seen.near * Math.pow(1.5, i)), seen.eye).z)
      assert(Math.abs(depths.head - 1) < 1e-12)
      assert(depths.zip(depths.tail).forall((nearer, farther) => nearer > farther))
      assert(depths.last > 0 && depths.last < 1e-10)
    }
  }

  test("the volume has five planes and holds exactly what is in the picture beyond near") {
    val random = new Random(10)
    var inside = 0
    var outside = 0
    for (_ <- 0 until 200) {
      val seen = camera(random, limit = 1e5)
      val origin = Pga3dPoint(Math.rint(seen.eye.x), Math.rint(seen.eye.y), Math.rint(seen.eye.z))
      val volume = seen.volume(origin)
      assert(volume.planes.size == 5)
      for (_ <- 0 until 100) {
        val x = random.between(-0.5, 1.5)
        val y = random.between(-0.5, 1.5)
        val distance = seen.near * random.between(-1.0, 20.0)
        val margins = Seq(x, 1 - x, y, 1 - y, distance / seen.near - 1)
        if (margins.forall(margin => Math.abs(margin) > 1e-6)) {
          val place = (seen.eye + seen.towards(x, y) * distance - origin).toPointUnsafe
          val expected = distance > 0 && margins.forall(_ > 0)
          assert(volume.contains(place) == expected, s"$margins of $seen")
          if (expected) inside += 1 else outside += 1
        }
      }
    }
    assert(inside > 1000 && outside > 1000)
  }
}
