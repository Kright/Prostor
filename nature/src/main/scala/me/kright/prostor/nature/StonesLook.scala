package me.kright.prostor.nature

import me.kright.prostor.model.LinearColor

/** Stones that lie on a land: most on rock and heath and at the water, few in a meadow, none on a road.
 *
 * @param density 1 for as many as there are by themselves, 0 for none
 * @param spacing metres between them where they lie closest
 * @param end     metres from the eye to which they are drawn
 * @param rock    their colour, the mean of it; null: that of the ground they lie on
 * @param moss    on top of those that lie low */
final case class StonesLook(density: Double = 1, spacing: Double = 5, end: Double = 1200, seed: Int = 5, rock: LinearColor | Null = null,
                            moss: LinearColor = LinearColor(0.050, 0.070, 0.022)) derives CanEqual {
  require(density >= 0 && spacing >= 1 && end >= 10 * spacing, s"stones $spacing m apart to $end m, $density of them")
}


object StonesLook {
  val none: StonesLook = StonesLook(density = 0)
}
