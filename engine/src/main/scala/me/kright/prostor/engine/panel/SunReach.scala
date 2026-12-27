package me.kright.prostor.engine.panel

import me.kright.prostor.light.SunShadows

/** How far the sun casts shadows, in the words of a menu. */
private[engine] enum SunReach(val words: String, levels: Int, nearest: Double, ratio: Double) derives CanEqual {
  case Near extends SunReach("500 m", levels = 3, nearest = 20, ratio = 5)
  case Usual extends SunReach("1 km", levels = 5, nearest = 12, ratio = 3)
  case Far extends SunReach("9 km", levels = 7, nearest = 12, ratio = 3)

  def in(sun: SunShadows): SunShadows = sun.copy(levels = levels, nearest = nearest, ratio = ratio)
}
