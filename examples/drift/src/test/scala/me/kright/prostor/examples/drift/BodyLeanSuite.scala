package me.kright.prostor.examples.drift

import org.scalatest.funsuite.AnyFunSuite

class BodyLeanSuite extends AnyFunSuite {
  private def after(seconds: Double, ahead: Double, left: Double, lean: BodyLean = new BodyLean): BodyLean = {
    for (_ <- 0 until (seconds * 240).toInt) lean.step(ahead, left, dt = 1.0 / 240)
    lean
  }

  test("the nose goes down by the brake and up with the throttle, a turn leans the body out of it, by few degrees") {
    val braked = after(3, ahead = -9, left = 0)
    assert(braked.forwards > 0.02 && braked.forwards < 0.05 && braked.clockwise == 0)
    assert(after(3, ahead = 5, left = 0).forwards < -0.01)
    assert(after(3, ahead = 0, left = 9).clockwise > 0.03 && after(3, ahead = 0, left = -9).clockwise < -0.03, "to the left it leans to the right")
  }

  test("let go, it swings over once and stands straight again") {
    val lean = after(3, ahead = -9, left = 0)
    val swung = for (_ <- 0 until 240) yield after(1.0 / 240, ahead = 0, left = 0, lean).forwards
    assert(swung.min < -0.002)
    assert(Math.abs(after(3, ahead = 0, left = 0, lean).forwards) < 1e-4)
  }
}
