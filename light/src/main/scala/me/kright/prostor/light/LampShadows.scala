package me.kright.prostor.light

import me.kright.prostor.light.shadow.ShadowTile

/** The maps of lamps.
 *
 * @param megabytes    for all of them, in pages of 8, which are made when they are needed
 * @param texelsAFrame are drawn at most, but for one map at least
 * @param side         of the map of a lamp nearer than 20 m, texels; half of it to 40 m, and so on */
final case class LampShadows(megabytes: Int = 128, texelsAFrame: Int = 16 << 20, side: Int = 2048,
                             filter: ShadowFilter = ShadowFilter.Tent7, bias: ShadowBias = ShadowBias()) {
  require(megabytes >= 8, s"$megabytes MB for the maps of lamps: a page is 8")
  require(filter != ShadowFilter.Penumbra, "the penumbra is of the sun alone, not of lamps")
  require(texelsAFrame > 0, s"$texelsAFrame texels a frame for the maps of lamps")
  require(side >= 128 && side <= ShadowTile.pageSide && Integer.bitCount(side) == 1, s"maps of lamps of $side texels: a power of two from 128 to ${ShadowTile.pageSide}")

  def pages: Int = megabytes / 8

  def texels: Long = pages.toLong * ShadowTile.pageSide * ShadowTile.pageSide

  private[light] def hasMapsOf(other: LampShadows): Boolean = copy(filter = other.filter, bias = other.bias) == other
}


object LampShadows {
  /** where there may be none too */
  given CanEqual[LampShadows | Null, LampShadows | Null] = CanEqual.derived
}
