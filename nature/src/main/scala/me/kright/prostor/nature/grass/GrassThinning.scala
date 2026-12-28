package me.kright.prostor.nature.grass

/** How grass gets thinner with the distance. A blade is never narrower than a pixel or so, for a pixel with four blades in it is lit four times; so far ones are wider, and there are fewer of
 * them. Each blade has a rank from 0 to 1 and gets shorter to nothing where the share of those that stay falls to it, so nothing leaps; a coarser version of a square begins where all blades that it
 * lacks are gone by that. */
private[nature] object GrassThinning {
  /** metres across a blade at its foot, near the eye */
  inline val wide = 0.009
  /** pixels across the foot of a blade at least */
  inline val narrowest = 2.1
  /** the share of blades falls with this power of the distance */
  inline val power = 1.7
  /** a blade is short from this many times its rank down to it */
  inline val fading = 1.35
  /** metres: a square may stand on a slope, its versions are chosen by the ball around a level one */
  inline val slope = 1.5

  /** Radians of a pixel, in steps: each other one is another set of distances for all squares. Finer than some there are no more blades than are to be paid for. */
  def pixelOf(angle: Double): Double = Math.max(Math.pow(2, Math.round(4 * Math.log(angle) / Math.log(2)) / 4.0), finest)

  /** metres from which on no more than this share of them stands
   *
   * @param wide of one near the eye, metres */
  def distanceOf(share: Double, wide: Double, pixel: Double): Double = wide / (narrowest * pixel) * Math.pow(share, -1 / power) - slope

  private inline val finest = 0.0005
}
