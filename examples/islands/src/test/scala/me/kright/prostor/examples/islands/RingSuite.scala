package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.Placement
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class RingSuite extends AnyFunSuite {
  private val ring = Ring(Pga3dPoint(100, 60, -40), axis = Pga3dVector(0.6, 0, 0.8))
  private val aside = Pga3dVector(0.8, 0, -0.6)
  private val up = Pga3dVector(0, 1, 0)

  test("a way through the ring counts once from either side, however long the steps are and wherever they end") {
    for (side <- ArraySeq(1, -1); step <- ArraySeq(0.25, 0.3, 1.0, 7.0); off <- ArraySeq(Pga3dVector(0, 0, 0), aside * 17.9, up * -17.9, (aside + up) * 12.5)) {
      val path = for (i <- -40 to 40) yield ring.center + ring.axis * (side * step * i) + off
      assert(passes(path) == 1, s"side $side, step $step, off $off")
    }
  }

  test("aslant it counts by where its plane is crossed, not by where the step ends") {
    val (from, to) = (ring.center - ring.axis + aside * 17, ring.center + ring.axis * 2 + aside * 20)
    assert(ring.isPassed(from, ring.center + (ring.axis + aside * 18.5)) && ring.isPassed(from, to - aside * 0.5) && !ring.isPassed(from, to + aside * 2))
  }

  test("past the edge it does not count from either side") {
    for (side <- ArraySeq(1, -1); off <- ArraySeq(aside * 18.1, up * 18.1, (aside + up) * -12.9)) {
      assert(passes(for (i <- -40 to 40) yield ring.center + ring.axis * (side * 0.3 * i) + off) == 0, s"side $side, off $off")
    }
  }

  test("a plane that is slow, stops in the ring and goes on counts once; one that turns back before it, not at all") {
    for (side <- ArraySeq(1, -1)) {
      val through = ArraySeq(-0.02, -0.01, 0.0, 0.0, 0.0, 0.01, 0.02)
      val back = ArraySeq(-0.02, -0.01, -0.001, -0.01, -0.02)
      assert(passes(through.map(metres => ring.center + ring.axis * (side * metres))) == 1)
      assert(passes(back.map(metres => ring.center + ring.axis * (side * metres))) == 0)
    }
  }

  test("a race counts its next ring from behind, tells of one out of turn and does not count it, and begins anew with the first") {
    val race = new Race(new Archipelago)
    def flyThrough(ring: Ring, side: Int): Unit = {
      race.fly(Placement.looking(ring.center - ring.axis * (30 * side), ring.center))
      for (_ <- 0 until 120) race.step(Pilot.stick(race.flight, ring.axis * side, throttle = 0.9), dt = 1.0 / 120)
    }
    flyThrough(race.rings(1), side = 1)
    assert(race.passed == 0 && race.isOutOfTurn)
    flyThrough(race.rings(0), side = -1)
    assert(race.passed == 1 && !race.isOutOfTurn)
    flyThrough(race.rings(0), side = 1)
    assert(race.passed == 1)
    flyThrough(race.rings(1), side = 1)
    assert(race.passed == 2)
    race.beginAnew()
    flyThrough(race.rings(0), side = -1)
    assert(race.passed == 1 && !race.isCrashed)
  }

  private def passes(path: Seq[Pga3dPoint]): Int = path.lazyZip(path.tail).count(ring.isPassed(_, _))
}
