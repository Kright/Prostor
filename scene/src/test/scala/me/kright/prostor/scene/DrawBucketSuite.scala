package me.kright.prostor.scene

import me.kright.prostor.model.{LinearColor, Material, MaterialState}
import org.scalatest.funsuite.AnyFunSuite

class DrawBucketSuite extends AnyFunSuite {
  test("things go into another bucket by sides, holes, layer, glass, its hue and light from behind, not by numbers of the material") {
    val paint = Material("paint")
    val others = Seq(paint.copy(doubleSided = true), paint.copy(state = MaterialState.CutOut(0.5)), paint.copy(state = MaterialState.Marking(1)), paint.copy(state = MaterialState.Marking(2)),
      paint.copy(transmission = 1), paint.copy(diffuseTransmission = 0.5))
    for (other <- others) assert(DrawBucket.isOther(paint, other) && DrawBucket.isOther(other, paint), other)
    val glass = Material("glass", transmission = 1)
    assert(DrawBucket.isOther(glass, glass.copy(baseColor = LinearColor(1, 1, 0.9))) && !DrawBucket.isOther(glass, glass.copy(baseColor = LinearColor(0.5, 0.5, 0.5))))
    assert(!DrawBucket.isOther(paint, paint.copy(baseColor = LinearColor(1, 0, 0))))
    assert(!DrawBucket.isOther(paint, paint.copy(roughness = 0.125)))
    assert(!DrawBucket.isOther(paint.copy(state = MaterialState.CutOut(0.5)), paint.copy(state = MaterialState.CutOut(0.75))))
  }
}
