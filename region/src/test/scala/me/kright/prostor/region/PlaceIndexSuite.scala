package me.kright.prostor.region

import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class PlaceIndexSuite extends AnyFunSuite {
  private val index = new PlaceIndex(ArraySeq.range(0, 100))(i => Jts.box(GroundPoint(10 * i, 0), GroundPoint(10 * i + 5, -5)))

  test("what touches a box or a place is found, and nothing else") {
    assert(index.near(Jts.box(GroundPoint(15, 0), GroundPoint(30, 8))).toSet == Set(1, 2, 3))
    assert(index.near(GroundPoint(25, -5)) == ArraySeq(2) && index.near(GroundPoint(27, -2)).isEmpty)
  }

  test("an index of nothing finds nothing") {
    assert(new PlaceIndex(ArraySeq.empty[GroundPoint])(at => Jts.box(at, at)).near(GroundPoint(0, 0)).isEmpty)
  }
}
