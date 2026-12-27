package me.kright.prostor.light

import me.kright.prostor.light.shadow.ShadowTile

/** The maps of [[PreciseBoxes]].
 *
 * @param megabytes   for all of them, by whole pages of 8
 * @param boxes       that have maps of their own at once
 * @param side        of the largest map of the sun, texels: a half of it is a quarter of the texels to draw, twice as large
 * @param lamps       that have a map in one box, the brightest there; 0 for the sun alone
 * @param lampSide    as `side`, of the map of a lamp; one of 4096 takes 32 MB
 * @param finestTexel metres: a map has no finer ones, however near the eye is */
final case class PreciseShadows(megabytes: Int = 24, boxes: Int = 4, side: Int = 2048, lamps: Int = 4, lampSide: Int = 1024, finestTexel: Double = 0.0015,
                                filter: ShadowFilter = ShadowFilter.Tent7, bias: ShadowBias = ShadowBias()) {
  require(megabytes >= 8, s"$megabytes MB for precise shadows: a page is 8")
  require(filter != ShadowFilter.Penumbra, "precise shadows have the penumbra of the sun when SunShadows has it")
  require(boxes >= 1 && boxes <= 16, s"$boxes boxes with precise shadows: from 1 to 16")
  require(lamps >= 0 && lamps <= 8, s"$lamps lamps with precise shadows in a box: from 0 to 8")
  require(finestTexel >= 0.0001 && finestTexel <= 1, s"precise shadows with texels of $finestTexel m: from 0.0001 to 1")
  requireSide(side, "of the sun")
  requireSide(lampSide, "of lamps")

  /** of [[ShadowTile.pageSide]] squared */
  def pages: Int = megabytes / 8

  private[light] def hasMapsOf(other: PreciseShadows): Boolean = copy(filter = other.filter, bias = other.bias) == other

  private def requireSide(side: Int, whose: String): Unit = {
    require(side >= 256 && side <= ShadowTile.largeSide && Integer.bitCount(side) == 1,
      s"precise shadows $whose of $side texels: a power of two from 256 to ${ShadowTile.largeSide}")
  }
}


object PreciseShadows {
  /** where there may be none too */
  given CanEqual[PreciseShadows | Null, PreciseShadows | Null] = CanEqual.derived
}
