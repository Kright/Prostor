package me.kright.prostor.light

/** How soft the edges of shadows are, by texels of their maps.
 *
 * @param reach texels from a place to the farthest one that is read */
enum ShadowFilter(val reach: Int) derives CanEqual {
  /** the four texels around a place, by one tap: teeth */
  case Hardware extends ShadowFilter(ShadowFilter.tentReach)
  /** 5×5 texels by 9 taps */
  case Tent5 extends ShadowFilter(ShadowFilter.tentReach)
  /** 7×7 texels by 16 taps: the steadiest */
  case Tent7 extends ShadowFilter(ShadowFilter.tentReach)
  /** of the sun alone: as wide as its disc makes it, by what casts there. In shaders that have [[LightGlsl.penumbra]], and [[Tent7]] in others */
  case Penumbra extends ShadowFilter(16)
}


object ShadowFilter {
  /** Maps of lamps and of boxes have so many texels beyond what they are for. */
  private[light] inline val tentReach = 4
}
