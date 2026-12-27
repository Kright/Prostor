package me.kright.prostor.stars

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.Illuminance
import me.kright.prostor.sky.Star
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class StarRulesSuite extends AnyFunSuite {
  private def at(rightAscension: Double, declination: Double): Pga3dVector = Star.towards(Math.toRadians(rightAscension), Math.toRadians(declination))

  private def entry(number: Int, visual: Double, spectralClass: String = "A 0", place: Pga3dVector = at(100, 20), isVariable: Boolean = false): DraperEntry =
    DraperEntry(number, place, Some(visual), photographic = Some(visual), spectralClass, isVariable)

  private def found(entries: DraperEntry*): ArraySeq[(Int, Double)] =
    new StarRules(ArraySeq.from(entries)).stars.map(star => (star.number, Math.round(star.magnitude * 100) / 100.0))

  test("the table of NASA is read by the names of its columns, without the extension and the magnitudes of -99.9") {
    val lines = ArraySeq(
      "field[hd_number] = int4:5d_index",
      "line[1] = dec hd_number pgmag ra spectral_type variability_flag vmag",
      "<DATA>",
      "40.95|19356|9.1|47.04|B 8|1|8.9|",
      "-1.5|100|-99.9|10|G 5|0|-99.9|",
      "-1.5|225301|7|10|G 5|0|7|",
      "<END>")
    val entries = DraperCatalogue.entries(lines)
    assert(entries.map(_.number) == ArraySeq(19356, 100))
    assert(entries(0) == DraperEntry(19356, at(47.04, 40.95), Some(8.9), Some(9.1), "B 8", isVariable = true))
    assert(entries(1).visual.isEmpty && entries(1).photographic.isEmpty)
  }

  test("two numbers with one place and one magnitude are the light of both, with two magnitudes they are two stars") {
    assert(found(entry(12, 4.5), entry(11, 4.5)) == ArraySeq((11, 4.5)))
    assert(found(entry(11, 4.5), entry(12, 4.6)) == ArraySeq((11, 4.5), (12, 4.6)))
    assert(found(entry(11, 4.5), entry(12, 4.5, place = at(100, 21))) == ArraySeq((11, 4.5), (12, 4.5)))
  }

  test("faint stars are left out, but not two that are seen as one") {
    assert(found(entry(11, 6.6), entry(12, 6.7, place = at(100, 21))) == ArraySeq((11, 6.6)))
    assert(found(entry(11, 7.0), entry(12, 7.1)) == ArraySeq((11, 7.0), (12, 7.1)))
  }

  test("nebulae, clusters and novae are not stars") {
    assert(found(entry(11, 5, "P D"), entry(12, 5, "C O"), entry(13, 5, "P E"), entry(14, 5, "O E", at(1, 2))) == ArraySeq((14, 5.0)))
  }

  test("a variable star is as bright as it usually is: Algol at its brightest, delta Cephei in the middle; of one that is not in the old books nothing is known") {
    assert(found(entry(19356, 8.9, isVariable = true)) == ArraySeq((19356, 2.1)))
    assert(found(entry(213306, 8.9, isVariable = true)) == ArraySeq((213306, 4.15)))
    assert(found(entry(224490, 5.0, isVariable = true)).isEmpty)
  }

  test("a century of its own motion moves 61 Cygni by 8.8' to the north-east, others stay") {
    val old = at(315, 38.4)
    val stars = new StarRules(ArraySeq(entry(201091, 5.57, place = old), entry(11, 5, place = old))).stars
    val way = stars(1).towards - old
    val north = Pga3dVector(0, 0, 1) - old * old.z
    assert(stars(0).towards == old)
    assert(Math.abs(Math.toDegrees(way.norm) * 60 - 8.79) < 0.05)
    assert(Math.abs(Math.toDegrees(way antiDotI north.normalizedByNorm) * 60 - 5.40) < 0.02)
  }

  test("from class to class a star is redder; without a number after the letter it is as red as its two magnitudes tell") {
    val classes = ArraySeq("O E", "B 0", "B 1", "B 2", "B 3", "B 5", "B 8", "B 9", "A 0", "A 2", "A 3", "A 5", "F 0", "F 2", "F 5", "F 8", "G 0", "G 5", "K 0", "K 2", "K 5",
      "M A", "M B", "M C", "N B")
    val colours = classes.map(one => ColourOfClass.of(entry(11, 5, one)))
    for ((bluer, redder) <- colours.zip(colours.tail)) assert(bluer <= redder && redder < bluer + 0.45)
    assert(colours.head == -0.24 && Math.abs(colours(classes.indexOf("K 0")) - 1.0) < 0.1)
    assert(Math.abs(ColourOfClass.of(DraperEntry(11, at(0, 0), Some(5), Some(5.7), "G")) - 0.7) < 1e-9)
  }

  test("the red classes are drawn with the temperature that was measured") {
    val measured = Star.light(0, ColourOfClass.of(entry(11, 5, "M A")))
    val known = Illuminance.ofKelvin(3730, lux = 2.54e-6)
    assert(Math.abs(measured.r / known.r - 1) < 1e-3 && Math.abs(measured.b / known.b - 1) < 1e-2)
  }
}
