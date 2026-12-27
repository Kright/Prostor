package me.kright.prostor.stars

import me.kright.gametools.pga3d.Pga3dVector

/** A line of the Henry Draper Catalogue.
 *
 * @param towards       at the equator of J2000, as the star stood in 1900
 * @param spectralClass as `K 0`, `M A`, `G`; nebulae are `P A` to `P F`, novae `P E` and `P C`, clusters `C O`
 * @param isVariable    the catalogue says so instead of a magnitude */
final case class DraperEntry(number: Int, towards: Pga3dVector, visual: Option[Double], photographic: Option[Double], spectralClass: String, isVariable: Boolean = false) derives CanEqual
