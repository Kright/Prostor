package me.kright.prostor.light

import me.kright.prostor.light.shadow.LampSizes

import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

class LampSizesSuite extends AnyFunSuite {
  private val cone = Math.cos(1.0)

  private def sides(sizes: LampSizes, metres: Double*): ArraySeq[Int] = {
    val before = sizes.lamps.side.clone
    val changed = ArrayBuffer[Int]()
    sizes.lamps.reserve(metres.size)
    sizes.begin()
    for ((away, lamp) <- metres.zipWithIndex) sizes.want(lamp, away, cone)
    sizes.fit(sizes.settings.texels)(changed += _)
    assert(changed == metres.indices.filter(lamp => (if (lamp < before.length) before(lamp) else 0) != sizes.lamps.side(lamp)))
    ArraySeq.from(sizes.lamps.side.take(metres.size))
  }

  test("the side of a map is halved with each doubling of the distance from 20 m on, beams under 90 degrees and points have a half of it") {
    val sizes = new LampSizes(LampShadows(), new LampMapsReport)
    for ((metres, side) <- ArraySeq(0.0 -> 2048, 19.9 -> 2048, 20.0 -> 1024, 39.9 -> 1024, 40.0 -> 512, 500.0 -> 64, 10_000.0 -> 64)) {
      for ((halfAngle, share, faces) <- ArraySeq((1.3, 1, 1), (0.79, 1, 1), (0.78, 2, 1), (0.1, 2, 1), (1.4, 2, 6), (Math.PI, 2, 6))) {
        sizes.lamps.reserve(1)
        sizes.wantNothing(0)
        sizes.want(0, metres, Math.cos(halfAngle))
        assert(sizes.lamps.wanted(0) == Math.max(side / share, 64) && sizes.lamps.faces(0) == faces, s"$metres m, $halfAngle")
      }
    }
  }

  test("a map gets smaller at 22 m and larger at 20") {
    val sizes = new LampSizes(LampShadows(), new LampMapsReport)
    assert(ArraySeq(19.0, 21.0, 21.9, 22.1, 21.0, 20.1, 19.9).flatMap(sides(sizes, _)) == ArraySeq(2048, 2048, 2048, 1024, 1024, 1024, 2048))
  }

  test("what is over the budget halves the largest maps only, and they come back") {
    val report = new LampMapsReport
    val sizes = new LampSizes(LampShadows(megabytes = 16), report)
    assert(sides(sizes, 10, 10, 10, 50) == ArraySeq(1024, 1024, 1024, 512))
    assert(report.smaller == 3 && report.withoutMap == 0 && report.wanted == 24.5)
    assert(sides(sizes, 10, 50, 50, 50) == ArraySeq(2048, 512, 512, 512))
    assert(report.smaller == 0 && report.wanted == 9.5)
  }

  test("maps come back only when a tenth of the budget would be left") {
    val sizes = new LampSizes(LampShadows(megabytes = 16), new LampMapsReport)
    assert(sides(sizes, 10, 30, 30, 30, 50) == ArraySeq(2048, 1024, 1024, 1024, 512))
    assert(sides(sizes, 10, 10, 30, 30, 50) == ArraySeq(1024, 1024, 1024, 1024, 512))
    assert(sides(sizes, 10, 30, 30, 30, 50) == ArraySeq(1024, 1024, 1024, 1024, 512))
    assert(sides(sizes, 10, 30, 30, 30, 10_000) == ArraySeq(2048, 1024, 1024, 1024, 64))
  }

  test("where the least maps do not fit the farthest have none, in whatever order they are") {
    val report = new LampMapsReport
    val sizes = new LampSizes(LampShadows(megabytes = 8), report)
    val metres = ArraySeq.tabulate(1500)(i => 30.0 + (i * 701) % 1500)
    val found = sides(sizes, metres*)
    assert(found == metres.map(away => if (away < 30 + 1024) 64 else 0))
    assert(report.withoutMap == 1500 - 1024)
  }
}
