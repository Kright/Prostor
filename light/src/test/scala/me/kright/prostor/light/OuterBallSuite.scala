package me.kright.prostor.light

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.prostor.light.sun.OuterBall
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Random

class OuterBallSuite extends AnyFunSuite {
  private def ball(x: Double, r: Double) = Pga3dSphere(Pga3dPoint(x, 0, 0), r)

  test("what is left out is within a ball that is not") {
    val random = new Random(1)
    var leftOut = 0
    for (_ <- 0 until 200) {
      val balls = ArraySeq.fill(50)(Pga3dSphere(Pga3dPoint(random.between(-3.0, 3.0), random.between(-3.0, 3.0), random.between(-3.0, 3.0)), Math.pow(random.nextDouble(), 3) * 4))
      val outer = new OuterBall
      val (kept, others) = balls.partition(ball => outer.isNew(ball))
      for (other <- others) assert(kept.exists(ball => (ball.center - other.center).norm + other.r <= ball.r + 1e-9), s"$other")
      leftOut += others.size
    }
    assert(leftOut > 500)
  }

  test("a part that juts out does not hide the hull from the parts after it, the next car does") {
    val outer = new OuterBall
    val car = ArraySeq(ball(0, 2), ball(1.8, 0.5), ball(1, 0.4), ball(-1, 0.4))
    assert(car.map(part => outer.isNew(part)) == ArraySeq(true, true, false, false))
    assert(ArraySeq(ball(8, 2), ball(9, 0.4), ball(0, 0.1)).map(part => outer.isNew(part)) == ArraySeq(true, false, true))
    outer.clear()
    assert(outer.isNew(ball(0, 0.1)))
  }
}
