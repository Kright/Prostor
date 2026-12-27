package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.TestCameras
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

class SteppedPoseSuite extends AnyFunSuite {
  private def moved(x: Double): Pga3dMotor = Pga3dTranslator.addVector(Pga3dVector(x, 0, 0)).toMotor

  private def distance(a: Pga3dMotor, b: Pga3dMotor): Double =
    Seq(Pga3dPoint(0, 0, 0), Pga3dPoint(1, 0, 0), Pga3dPoint(0, 1, 0)).map(point => (a.sandwich(point).toPointUnsafe - b.sandwich(point).toPointUnsafe).norm).max

  test("it is the step before at 0, the last one at 1 and goes evenly between; a pose at rest rests") {
    val random = new Random(6)
    for (_ <- 0 until 200) {
      val first = TestCameras.pose(random, limit = 1e4)
      val turn = TestCameras.pose(random, limit = 0.1).pow(0.1)
      val second = first.geometric(turn)
      val pose = new SteppedPose(first)
      assert(distance(pose.at(0.3), first) < 1e-6)
      pose.step(second)
      assert(distance(pose.at(0), first) < 1e-6 && distance(pose.at(1), second) < 1e-6)
      assert(distance(pose.at(0.25), first.geometric(turn.pow(0.25))) < 1e-6)
    }
  }

  test("a motor of the other sign is the same pose: there is no turn on the way") {
    val random = new Random(7)
    for (_ <- 0 until 200) {
      val first = TestCameras.pose(random, limit = 10)
      val turn = TestCameras.pose(random, limit = 0.1).pow(0.1)
      val pose = new SteppedPose(first)
      pose.step(-first.geometric(turn))
      assert(distance(pose.at(0.5), first.geometric(turn.pow(0.5))) < 1e-6)
    }
  }

  test("a jump shows nothing between") {
    val pose = new SteppedPose(moved(0))
    pose.step(moved(1))
    pose.jump(moved(100))
    assert(Seq(0.0, 0.5, 1.0).forall(share => distance(pose.at(share), moved(100)) < 1e-9))
    assert(distance(pose.now, moved(100)) == 0)
  }

  test("frames of 1/144 s over steps of 1/60 s: an even speed is shown evenly") {
    val physics = new FixedStep(1.0 / 60)
    val pose = new SteppedPose(moved(0))
    var steps = 0
    val seen = Seq.fill(1000) {
      physics.advance(1.0 / 144) {
        steps += 1
        pose.step(moved(steps * 0.5))
      }
      pose.at(physics.share).origin.x
    }
    val ways = seen.zip(seen.drop(1)).drop(5).map((before, now) => now - before)
    assert(ways.forall(way => Math.abs(way - 30.0 / 144) < 1e-9))
  }
}
