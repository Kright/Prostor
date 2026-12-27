package me.kright.prostor.light

/** By how much nearer to the light a place is asked for than it is, or it would shade itself: of each reason for that, how many times what it needs. More takes
 * stripes from thin and one-sided walls, less takes away the light that leaks in at their feet.
 *
 * @param steps  for the 16 bits of a map
 * @param texels for the width of a texel
 * @param slope  for a triangle that is steep to the light */
final case class ShadowBias(steps: Double = 1, texels: Double = 1, slope: Double = 1) derives CanEqual {
  for ((name, times) <- Seq("steps" -> steps, "texels" -> texels, "slope" -> slope)) {
    require(times >= 0 && times <= 100, s"bias.$name of shadows is $times: from 0 to 100")
  }
}
