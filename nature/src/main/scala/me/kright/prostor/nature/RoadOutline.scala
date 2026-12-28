package me.kright.prostor.nature

import scala.collection.immutable.ArraySeq

/** Outlines for [[RoadLine.swept]]: metres to the left and up of each corner, one after another around; a corner given twice is a sharp edge. */
object RoadOutline {
  /** a guard rail of steel, 0.45 to 0.75 m high, alike from both sides; its posts are things of their own */
  val rail: ArraySeq[(Double, Double)] = ArraySeq((-0.03, 0.45), (0.03, 0.45), (0.06, 0.51), (0.02, 0.6), (0.06, 0.69), (0.03, 0.75), (-0.03, 0.75), (-0.06, 0.69), (-0.02, 0.6), (-0.06, 0.51))
  /** 0.8 m wide, for wheels to go over: the border of a race track */
  val kerb: ArraySeq[(Double, Double)] = sharp(-0.4 -> -0.2, 0.4 -> -0.2, 0.4 -> 0.0, 0.3 -> 0.05, -0.3 -> 0.05, -0.4 -> 0.0)
  /** of concrete, 0.8 m high, broad at its foot */
  val wall: ArraySeq[(Double, Double)] = sharp(-0.3 -> -0.3, 0.3 -> -0.3, 0.3 -> 0.08, 0.12 -> 0.33, 0.08 -> 0.8, -0.08 -> 0.8, -0.12 -> 0.33, -0.3 -> 0.08)

  /** an outline all of whose corners are sharp edges */
  def sharp(corners: (Double, Double)*): ArraySeq[(Double, Double)] = ArraySeq.from(corners.flatMap(corner => Seq(corner, corner)))
}
