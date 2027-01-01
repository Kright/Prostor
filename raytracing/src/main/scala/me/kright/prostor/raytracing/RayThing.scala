package me.kright.prostor.raytracing

import me.kright.prostor.glsl.{GlslPiece, PackedBits}
import me.kright.prostor.scene.{DrawBucket, MaterialCoverage}

import scala.collection.immutable.ArraySeq

/** What an instance says of a thing that a ray has met: in the custom index the number of the object, in the offset the bits here. */
private[raytracing] object RayThing {
  val version: PackedBits = PackedBits("the version of a thing for rays", shift = 0, count = 20)
  val wideIndices: PackedBits = PackedBits("indices of 32 bits", shift = 20, count = 1)
  val cutOut: PackedBits = PackedBits("a cut-out", shift = 21, count = 1)
  val glass: PackedBits = PackedBits("a thing that light goes through", shift = 22, count = 1)
  val standIn: PackedBits = PackedBits("a RayStandIn", shift = 23, count = 1)
  /** `VkGeometryInstanceFlagBitsKHR` */
  private val flags = PackedBits("the flags of an instance", shift = 24, count = 8)
  private inline val bothSides = 1
  private inline val frontIsCounterClockwise = 2
  private inline val opaque = 4
  private inline val notOpaque = 8

  /** all but the version; 0 for what rays go past, which no kind is */
  def kindOf(bucket: DrawBucket, hasGlass: Boolean): Int = {
    val isGlass = bucket.coverage == MaterialCoverage.Blended
    val isCutOut = bucket.coverage == MaterialCoverage.CutOut
    if (bucket.coverage == MaterialCoverage.Marking || isGlass && !hasGlass) 0
    else {
      val sides = if (bucket.doubleSided) bothSides else 0
      // a hole is found by the shader that traces, which is asked about each triangle of what is not opaque
      val holes = if (isCutOut) notOpaque else opaque
      wideIndices(if (bucket.wideIndices) 1 else 0) | cutOut(if (isCutOut) 1 else 0) | glass(if (isGlass) 1 else 0) | standIn(if (bucket.materialType == RayStandIn.name) 1 else 0) | flags(sides | frontIsCounterClockwise | holes)
    }
  }

  val glsl: GlslPiece = new GlslPiece("ray_thing", ArraySeq.empty,
    s"""// gives: int rayVersionOf(int thing); bool hasWideIndices(int thing); bool isRayCutOut(int thing); bool isRayGlass(int thing); bool isRayStandIn(int thing)
       |// gives: uint rayMaskOf(int side)
       |// thing: rayQueryGetIntersectionInstanceShaderBindingTableRecordOffsetEXT
       |int rayVersionOf(int thing) { return ${version.glsl("thing")}; }
       |bool hasWideIndices(int thing) { return ${wideIndices.glsl("thing")} != 0; }
       |bool isRayCutOut(int thing) { return ${cutOut.glsl("thing")} != 0; }
       |bool isRayGlass(int thing) { return ${glass.glsl("thing")} != 0; }
       |bool isRayStandIn(int thing) { return ${standIn.glsl("thing")} != 0; }
       |// Of a query, for the version of `shownSide` of whatever is in the middle of a switch: a ray from one of two versions would soon meet the other one, which lies as near as they
       |// differ. sideOfWhole: that which holds the most samples.
       |uint rayMaskOf(int side) { return 1u << side; }
       |""".stripMargin)
}
