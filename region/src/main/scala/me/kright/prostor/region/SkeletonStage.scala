package me.kright.prostor.region

/** How the edges go on their way inwards.
 *
 * @param until metres from the outline where it ends
 * @param speed of an edge by its number, 1 or 0: one that stands still becomes a gable */
final class SkeletonStage(val until: Double, val speed: Int => Double)


object SkeletonStage {
  /** all edges to the end */
  val whole: SkeletonStage = new SkeletonStage(Double.PositiveInfinity, _ => 1)

  def gabled(isGable: Int => Boolean, until: Double = Double.PositiveInfinity): SkeletonStage = new SkeletonStage(until, edge => if (isGable(edge)) 0 else 1)
}
