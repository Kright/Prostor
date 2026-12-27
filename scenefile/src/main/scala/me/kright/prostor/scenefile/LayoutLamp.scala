package me.kright.prostor.scenefile

import me.kright.prostor.model.LinearColor

/** A lamp: a [[LayoutThing]] by itself, or one more at each thing of a [[LayoutModel]].
 *
 * @param node    of a model alone, by its name or the end of its path: the lamp shines along its +z, and what of it emits is the lens; null: along that of the thing itself
 * @param candela along the axis
 * @param kelvin  1900 a candle, 2700 a bulb, 6500 a white LED; null: as `color` says, and without that 6500
 * @param inner   radians from the axis to where the light begins to fall: less than `outer`, and 0 without that
 * @param outer   radians from the axis to where there is no light any more; null: alike all around
 * @param reach   metres, where its light has come to nothing; null: where it gives 1 lx. For lamps that are many
 * @param color   linear, of light that is no hot body, in place of `kelvin`; how bright it is does not matter, that is told by the candela */
final case class LayoutLamp(node: String | Null = null, candela: Double, kelvin: Double | Null = null, inner: Double = 0, outer: Double | Null = null, reach: Double | Null = null,
                            color: LinearColor | Null = null) derives CanEqual {
  LayoutChecks.check(candela >= 0 && LayoutChecks.isFinite(candela))(s"a lamp of $candela candela")
  LayoutChecks.check(kelvin == null || color == null)(s"a lamp of $kelvin K and of the color $color: leave one of them")
  LayoutChecks.check(kelvin == null || kelvin >= LayoutLamp.leastKelvin && kelvin <= LayoutLamp.mostKelvin)(s"a lamp of $kelvin K: the colour of light is known from 1667 to 25000 K")
  LayoutChecks.check(outer == null || outer > 0 && outer <= Math.PI)(s"a lamp that shines to $outer radians from its axis: above 0, up to π")
  LayoutChecks.check(outer != null || inner == 0)(s"a lamp whose light falls from $inner radians and that has no `outer`, where it ends: tell that too")
  LayoutChecks.check(outer == null || inner >= 0 && inner < outer)(s"a lamp whose light falls from $inner radians to $outer: `inner` is 0 or more, and less than `outer`")
  LayoutChecks.check(reach == null || reach >= 0 && LayoutChecks.isFinite(reach))(s"a lamp that reaches $reach m")
  LayoutChecks.check(LayoutChecks.isLight(color) && (color == null || color.r + color.g + color.b > 0))(s"a lamp of the color $color: linear, 0 and more, and not all of them 0")

  /** The cone made wider or narrower, rounded to 1e-5 radians: the light begins to fall at the same share of it. All around becomes a cone too. */
  def opened(to: Double): LayoutLamp = {
    val before = outer
    val next = Math.clamp(LayoutRounding.radians(to), LayoutLamp.leastOuter, Math.PI)
    if (before != null && before == next) this
    else copy(inner = if (before == null) 0 else Math.min(LayoutRounding.radians(inner * next / before), next - LayoutLamp.leastFall), outer = next)
  }

  /** The light begins to fall there, rounded as well and always within the cone; nothing for a lamp without one. */
  def falling(from: Double): LayoutLamp = {
    val end = outer
    if (end == null) this else copy(inner = Math.clamp(LayoutRounding.radians(from), 0.0, Math.max(0, end - LayoutLamp.leastFall)))
  }
}


object LayoutLamp {
  given CanEqual[LayoutLamp | Null, LayoutLamp | Null] = CanEqual.derived

  /** of a lamp that says neither `kelvin` nor `color` */
  inline val usualKelvin = 6500.0
  /** of the colours of hot bodies that are known */
  inline val leastKelvin = 1667.0
  inline val mostKelvin = 25_000.0
  /** radians: a hand opens a cone no less than that, half a degree */
  private inline val leastOuter = 0.00873
  /** between the edge and where the light begins to fall */
  private inline val leastFall = 0.001
}
