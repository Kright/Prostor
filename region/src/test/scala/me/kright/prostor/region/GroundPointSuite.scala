package me.kright.prostor.region

import org.scalatest.funsuite.AnyFunSuite

class GroundPointSuite extends AnyFunSuite {
  private val (from, to) = (GroundPoint(2, 1), GroundPoint(10, 1))

  test("the nearest place on a piece is beside it, or the end that is passed") {
    assert(GroundPoint(5, 7).nearestOn(from, to) == GroundPoint(5, 1))
    assert(GroundPoint(-3, 4).nearestOn(from, to) == from)
    assert(GroundPoint(30, 4).nearestOn(from, to) == to)
  }

  test("on a piece without length the nearest place is that place") {
    assert(GroundPoint(5, 7).nearestOn(from, from) == from)
  }

  test("a way crosses what goes to its right by more than 0") {
    val way = to - from
    assert(way.cross(way.right) == 64 && way.right.cross(way) == -64 && way.cross(way * 3) == 0)
  }

  test("beside a bend a line is as far from both of its pieces") {
    val line = GroundLine.of(GroundPoint(0, 0), GroundPoint(10, 0), GroundPoint(10, 10))
    val corner = line.points(1) + line.rightAt(1) * 2
    assert((corner - GroundPoint(8, 2)).length < 1e-12 && line.rightAt(0) == GroundPoint(0, 1))
  }
}
