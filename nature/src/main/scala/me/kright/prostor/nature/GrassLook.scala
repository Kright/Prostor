package me.kright.prostor.nature

import me.kright.prostor.model.LinearColor

/** Another `end`, `density` or `isCards` is there some frames later, all else at once.
 *
 * @param tall     metres of the tallest blades of a meadow; most have a half
 * @param end      metres from the eye where there is none any more; it gets shorter from half of that on
 * @param density  times as many blades: the price goes with it
 * @param flowers  times as many of them, 0 for none, 3 at most
 * @param isCards  pictures of tufts in place of blades: coarser near the eye and without flowers, for a card that is slow with triangles
 * @param green    null for that of the [[GroundLook]] it stands on, which is what is seen beyond its end; so `dry` and `heath` */
final case class GrassLook(tall: Double = 0.5, end: Double = 90, density: Double = 1, flowers: Double = 1, isCards: Boolean = false,
                           green: LinearColor | Null = null, dry: LinearColor | Null = null, heath: LinearColor | Null = null) derives CanEqual {
  require(tall > 0 && tall <= 1.5, s"grass of 0 to 1.5 m, not $tall")
  require(end >= 10 && end <= 250, s"grass ends 10 to 250 m from the eye, not $end")
  require(density >= 0 && density <= 4, s"a density of 0 to 4, not $density")
  require(flowers >= 0 && flowers <= 3, s"0 to 3 times the flowers, not $flowers")

  private[nature] def hasSameMesh(other: GrassLook): Boolean = end == other.end && density == other.density && isCards == other.isCards
}


object GrassLook {
  /** it costs nothing */
  val none: GrassLook = GrassLook(density = 0)
}
