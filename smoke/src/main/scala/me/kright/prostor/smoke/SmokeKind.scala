package me.kright.prostor.smoke

/** What a source gives. All of it is plain numbers: another kind is another value.
 *
 * @param radius   m, of a puff when it is born
 * @param rise     m/s, the speed hot smoke gets upwards; it is lost as the smoke mixes with the air
 * @param spread   m²/s: a puff of radius `r` grows by `spread / r` m/s, and by its speed through the air
 * @param life     s after which 37 % of it is left
 * @param billows  how much the density of a puff changes inside it, in logarithms: 0 is an even ball, 1.2 soft, 1.35 cauliflower
 * @param fineness how many times the detail repeats over the radius of a puff
 * @param turbulence how many times that of open air: 1 folds a thin trail into lumps in some seconds, with 0.2 it stays a line
 * @param color    what its grains give back of the light */
final case class SmokeKind(radius: Double, rise: Double, spread: Double, life: Double, billows: Double, fineness: Double,
                           color: SmokeColor = SmokeColor.white, turbulence: Double = 1) derives CanEqual {
  require(radius > 0 && spread >= 0 && life > 0 && billows >= 0 && fineness > 0 && turbulence >= 0, s"not a kind of smoke: $this")
}


object SmokeKind {
  /** rubber that burns off a tyre which slides */
  val tyre: SmokeKind = SmokeKind(radius = 0.24, rise = 0.55, spread = 0.4, life = 22, billows = 1.2, fineness = 0.26)
  /** the same with a harder look: cauliflower */
  val tyreBillows: SmokeKind = tyre.copy(billows = 1.35, fineness = 0.4)
  /** thrown up from dry ground */
  val dust: SmokeKind = SmokeKind(radius = 0.3, rise = 0, spread = 0.5, life = 14, billows = 1.2, fineness = 0.3, color = SmokeColor(0.95, 0.88, 0.76))
  /** of a kettle, a hatch in a street, a cooling tower: it dries up */
  val steam: SmokeKind = SmokeKind(radius = 0.15, rise = 1.2, spread = 0.3, life = 4, billows = 1.2, fineness = 0.35)
  val exhaust: SmokeKind = SmokeKind(radius = 0.06, rise = 0.5, spread = 0.25, life = 5, billows = 1.0, fineness = 0.3)
}
