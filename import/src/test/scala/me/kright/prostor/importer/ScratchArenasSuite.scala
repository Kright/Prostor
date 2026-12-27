package me.kright.prostor.importer

import org.scalatest.funsuite.AnyFunSuite

import scala.util.Using

class ScratchArenasSuite extends AnyFunSuite {
  test("what was not closed one by one is closed with the whole") {
    val (first, second) = Using.resource(ScratchArenas()) { scratch =>
      val arenas = (scratch.open(), scratch.open())
      scratch.close(arenas(0))
      assert(!arenas(0).scope.isAlive && arenas(1).scope.isAlive)
      arenas
    }
    assert(!first.scope.isAlive && !second.scope.isAlive)
  }
}
