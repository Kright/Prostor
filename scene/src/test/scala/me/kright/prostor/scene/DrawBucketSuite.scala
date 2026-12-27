package me.kright.prostor.scene

import me.kright.prostor.model.{Material, MaterialState}
import org.scalatest.funsuite.AnyFunSuite

class DrawBucketSuite extends AnyFunSuite {
  test("things go into another bucket by sides, holes, layer, glass and light from behind, not by numbers of the material") {
    val paint = Material("paint")
    val others = Seq(paint.copy(doubleSided = true), paint.copy(state = MaterialState.CutOut(0.5)), paint.copy(state = MaterialState.Marking(1)), paint.copy(state = MaterialState.Marking(2)),
      paint.copy(transmission = 1), paint.copy(diffuseTransmission = 0.5))
    for (other <- others) assert(DrawBucket.isOther(paint, other) && DrawBucket.isOther(other, paint), other)
    assert(!DrawBucket.isOther(paint, paint.copy(roughness = 0.125)))
    assert(!DrawBucket.isOther(paint.copy(state = MaterialState.CutOut(0.5)), paint.copy(state = MaterialState.CutOut(0.75))))
  }
}
