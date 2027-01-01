package me.kright.prostor.scenery.streets

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.region.GroundCover
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class GroundPatternSuite extends AnyFunSuite {
  private val patterned = ArraySeq(GroundCover.Field, GroundCover.Works, GroundCover.Waste, GroundCover.Cinders)
  private val places = for (row <- ArraySeq.range(-40, 40); column <- ArraySeq.range(-40, 40)) yield (column * 97.3, row * 101.9)

  private def lightAt(cover: GroundCover, x: Double, z: Double): Double = {
    val color = GroundPattern.color(cover, x, z).nn
    color.r + color.g + color.b
  }

  test("open ground of kilometres repeats itself at no step along the axes") {
    for (cover <- patterned; step <- ArraySeq(256, 700, 1024, 1100)) {
      val lights = places.map((x, z) => lightAt(cover, x, z))
      val mean = lights.sum / lights.length
      val spread = lights.map(light => (light - mean) * (light - mean)).sum
      for ((toEast, toSouth) <- ArraySeq((step, 0), (0, step))) {
        val likeness = places.indices.map(i => (lights(i) - mean) * (lightAt(cover, places(i)(0) + toEast, places(i)(1) + toSouth) - mean)).sum / spread
        assert(likeness < 0.35, s"$cover after $toEast, $toSouth")
      }
    }
  }

  test("rock is as light in the mean as its cover tells, whichever way it looks, and darker in stripes that go down where it is steep") {
    val told = GroundCover.Rock.color.g
    for ((x, z) <- ArraySeq((1.0, 0.0), (0.0, -1.0), (0.7, 0.7)); up <- ArraySeq(0.4, 0.85, 1.0)) {
      val normal = Pga3dVector(x * Math.sqrt(1 - up * up), up, z * Math.sqrt(1 - up * up))
      val mean = places.map((x, z) => GroundPattern.ofRock(x, 0.3 * x + 0.2 * z, z, normal).g).sum / places.length
      assert(Math.abs(mean / told - 1) < 0.25, s"$normal: $mean, told $told")
    }
    def change(alongX: Double, up: Double): Double =
      places.map((x, z) => Math.abs(GroundPattern.ofRock(x + alongX, 100 + up, z, Pga3dVector(0, 0.4, 0.92)).g - GroundPattern.ofRock(x, 100, z, Pga3dVector(0, 0.4, 0.92)).g)).sum
    assert(change(alongX = 5, up = 0) > 2 * change(alongX = 0, up = 5))
  }

  test("from afar open ground is as light in the mean as its cover tells") {
    for (cover <- patterned if cover != GroundCover.Field) {
      val mean = places.map((x, z) => lightAt(cover, x, z)).sum / places.length
      val told = cover.color.r + cover.color.g + cover.color.b
      assert(Math.abs(mean / told - 1) < 0.2, s"$cover: $mean, told $told")
    }
  }
}
