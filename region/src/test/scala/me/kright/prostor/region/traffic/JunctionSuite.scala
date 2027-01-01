package me.kright.prostor.region.traffic

import org.scalatest.funsuite.AnyFunSuite

class JunctionSuite extends AnyFunSuite {
  for ((name, net, gone) <- Seq(("a ring of four lanes with five streets", DrawnJunctions.ring, 250), ("a crossing of two streets of six lanes", DrawnJunctions.crossing, 450)))
    test(s"for ten minutes $name lets cars through, and they do not drive through each other") {
      val traffic = TrafficWatch.cars(net, 400, onMetre = 0.02, seed = 11)
      traffic.hiddenFrom = 90
      traffic.seenTo = 300
      val watch = TrafficWatch.tenMinutes(traffic, 0, 0, within = 80)
      info(watch.told)
      assert(watch.overlap < 0.1, "seconds in a minute of a car")
      assert(watch.passed > gone)
      assert(watch.longest < 200)
    }

  test("round a ring one goes before who comes to it") {
    val net = DrawnJunctions.ring
    val turns = (0 until net.ways).filter(net.isTurn(_))
    assert(turns.exists(net.rank(_) == Crossings.intoRing))
    for (turn <- turns if net.rank(turn) == Crossings.intoRing; foe <- net.foes.slice(net.foeFirst(turn), net.foeFirst(turn + 1)))
      assert(net.rank(foe) <= 1 || net.rank(foe) == Crossings.intoRing)
  }

  test("two streets that cross at lights are never green together, and each is") {
    val net = DrawnJunctions.crossing
    val crossings = new Crossings(net, 1)
    val lit = (0 until net.ways).filter(way => net.isTurn(way) && !net.green(way).isNaN)
    assert(lit.map(net.green(_)).toSet.size == 2)
    val seen = Array.tabulate(Crossings.cycle.toInt) { second =>
      crossings.clock = second
      lit.filter(crossings.isGreen(_)).map(net.green(_)).toSet
    }
    assert(seen.forall(_.size <= 1))
    assert(seen.flatten.toSet.size == 2)
  }
}
