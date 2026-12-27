package me.kright.prostor.loading

/** Grains by steps of √2, so that a viewer who goes on changes a model now and then and not with each metre. */
private[loading] object GrainStep {
  /** all there is */
  inline val finest = -40
  /** half a million kilometres: the least there is */
  inline val coarsest = 58
  /** of a model that is not there, and of one that is not wanted */
  inline val none = Int.MaxValue

  /** that is as fine as asked, or finer */
  def of(grain: Double): Int = if (grain.isInfinite) none else if (grain <= 0) finest else Math.clamp(Math.floor(2 * Math.log(grain) / Math.log(2)).toLong, finest, coarsest)

  def grainOf(step: Int): Double = if (step == finest) 0 else Math.pow(2, 0.5 * step)
}
