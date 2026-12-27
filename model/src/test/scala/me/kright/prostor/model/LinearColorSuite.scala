package me.kright.prostor.model

import org.scalatest.funsuite.AnyFunSuite

class LinearColorSuite extends AnyFunSuite {
  test("known colours of a picker come to their light") {
    val orange = LinearColor.ofSrgb(1, 0.5, 0)
    assert(orange.r == 1 && orange.b == 0 && Math.abs(orange.g - 0.21404114) < 1e-8)
  }
}
