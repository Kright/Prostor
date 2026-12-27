package me.kright.prostor.model

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.matrix.{*, given}
import me.kright.gametools.pga3d.geom.Pga3dMatrix4d
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

class PlacementSuite extends AnyFunSuite {
  test("a placement, its matrix and its product with another agree") {
    val random = Random(12)
    for (_ <- 0 until 1000) {
      val a = randomPlacement(random)
      val b = randomPlacement(random)
      val point = Pga3dPoint.center + TestDirections.random(random)

      assert((a(point) - Pga3dMatrix4d.multiplyAffine(a.toMatrix, point)).norm < 1e-13)
      assert(((a * b)(point) - a(b(point))).norm < 1e-13)
      assert((a * b).toMatrix.equalsWithEps(a.toMatrix * b.toMatrix, 1e-13))
    }
  }

  test("it scales, then turns, then moves") {
    val place = Placement(Pga3dMotor.addVector(Pga3dVector(10, 0, 0)), scale = 2)
    assert(place(Pga3dPoint(1, 1, 0)) == Pga3dPoint(12, 2, 0))
  }

  test("what stands upright looks along +z, and to the right of it by its yaw") {
    val place = Placement.at(10, 0, 3, yaw = Math.PI / 2, scale = 2)
    assert((place(Pga3dPoint(0, 1, 1)) - Pga3dPoint(8, 2, 3)).norm < 1e-12)
    assert(Placement.at(1, 2, 3)(Pga3dPoint(0, 0, 1)) == Pga3dPoint(1, 2, 4))
  }

  test("a turn is a bank, then a pitch, then a yaw: to the right, nose up, right side down") {
    val (right, up, ahead) = (Pga3dVector(-1, 0, 0), Pga3dVector(0, 1, 0), Pga3dVector(0, 0, 1))
    def turned(way: Pga3dVector, yaw: Double = 0, pitch: Double = 0, bank: Double = 0): Pga3dVector = Placement.turn(yaw, pitch, bank).sandwich(way)

    val quarter = Math.PI / 2
    assert((turned(ahead, yaw = quarter) - right).norm < 1e-12 && (turned(ahead, pitch = quarter) - up).norm < 1e-12 && (turned(right, bank = quarter) + up).norm < 1e-12)
    val random = Random(5)
    for (_ <- 0 until 100) {
      val (yaw, pitch, bank) = (random.between(-3.0, 3.0), random.between(-1.5, 1.5), random.between(-3.0, 3.0))
      for (way <- Seq(right, up, ahead)) assert((turned(way, yaw, pitch, bank) - turned(turned(turned(way, bank = bank), pitch = pitch), yaw = yaw)).norm < 1e-12)
    }
  }

  test("the angles of a placement are those it was made of") {
    val random = Random(7)
    for (_ <- 0 until 10_000) {
      val (yaw, pitch, bank) = (random.between(-3.14, 3.14), random.between(-1.57, 1.57), random.between(-3.14, 3.14))
      val back = Placement.at(random.between(-1e4, 1e4), 5, 6, yaw, scale = 0.1, pitch, bank).angles
      assert(Math.abs(back.yaw - yaw) < 1e-9 && Math.abs(back.pitch - pitch) < 1e-9 && Math.abs(back.bank - bank) < 1e-9)
    }
  }

  test("angles at the edges give the same turn: straight up and down, about there, half a turn, more than a turn, a pose of the other sign") {
    val quarter = Math.PI / 2
    val pitches = Vector(0.0, 1, 1.5708, quarter, quarter - 1e-5, quarter - 1e-8, quarter - 1e-9, quarter - 1e-10, quarter - 1e-300, quarter + 1e-7, 2, Math.PI)
    val others = Vector(0.0, 1e-300, 1e-9, 1, quarter, Math.PI, Math.PI - 1e-9, 3.14159, 3.1416, 4, 2 * Math.PI, 7)
    def withMinus(angles: Vector[Double]): Vector[Double] = angles ++ angles.map(-_)

    for (pitch <- withMinus(pitches); yaw <- withMinus(others); bank <- withMinus(others)) {
      val place = Placement.at(0, 0, 0, yaw, pitch = pitch, bank = bank)
      for (place <- Vector(place, place.copy(pose = place.pose * -1.0))) {
        val (yawBack, pitchBack, bankBack) = place.angles
        val again = Placement.turn(yawBack, pitchBack, bankBack)
        assert(Math.abs(pitchBack) <= quarter && Math.abs(yawBack) <= Math.PI && Math.abs(bankBack) <= Math.PI)
        assert((again.axisX - place.pose.axisX).norm < 1e-6 && (again.axisY - place.pose.axisY).norm < 1e-6 && (again.axisZ - place.pose.axisZ).norm < 1e-8, (yaw, pitch, bank))
      }
    }
    assert(Placement.at(0, 0, 0, yaw = 1, pitch = quarter, bank = 0.25).angles.bank == 0)
  }

  test("what looks at a place has it on its +z, and the horizon level") {
    val random = Random(6)
    for (_ <- 0 until 100) {
      val (from, to) = (Pga3dPoint.center + TestDirections.random(random) * 30, Pga3dPoint.center + TestDirections.random(random) * 5)
      val pose = Placement.looking(from, to).pose
      assert((pose.origin - from).norm < 1e-12 && (pose.axisZ - (to - from).normalizedByNorm).norm < 1e-9 && Math.abs(pose.axisX.y) < 1e-12)
      assert(Placement.looking(from, to, bank = 0.2).pose.axisX.y > 0.01)
    }
  }

  test("a copy takes 72 bytes") {
    val copies = FlatArray.from(Array(Placement.id, Placement(Pga3dMotor.id, 3)))
    assert(copies.array.length * 8 == 2 * 72)
    assert(copies(1).scale == 3.0)
  }

  test("a scale that is not above 0 is refused") {
    for (scale <- Vector(0.0, -1.0, Double.NaN)) {
      intercept[IllegalArgumentException](Placement(Pga3dMotor.id, scale))
    }
  }

  private def randomPlacement(random: Random): Placement =
    Placement(
      Pga3dTranslator.addVector(TestDirections.random(random) * 5).geometric(AuthoredNode.randomRotation(random)),
      scale = Math.exp(random.nextGaussian()))
}
