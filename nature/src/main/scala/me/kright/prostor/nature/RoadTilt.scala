package me.kright.prostor.nature

import scala.collection.immutable.ArraySeq

/** How a [[Road]] leans to its sides, in radians, around its middle; positive where its left edge is the higher one, as in a bend to the right. */
enum RoadTilt derives CanEqual {
  /** only as far as an earlier road that it meets */
  case Level
  /** into each bend, so that at `speed` nothing is pushed aside; `most` at most */
  case ForSpeed(speed: Double, most: Double)
  /** at each point of the road, evened between them */
  case OfPoints(angles: ArraySeq[Double])
}


object RoadTilt {
  /** radians; a wall of death is a model */
  inline val steepest = 0.8

  /** @param speed metres a second
   * @param most radians: 0.02 to 0.07 on a public road, 0.1 on few, what it likes on a race track */
  def forSpeed(speed: Double, most: Double = 0.07): RoadTilt = ForSpeed(speed, most)

  def ofPoints(angles: Double*): RoadTilt = OfPoints(ArraySeq.from(angles))
}
