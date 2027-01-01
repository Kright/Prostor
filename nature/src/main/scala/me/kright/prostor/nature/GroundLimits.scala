package me.kright.prostor.nature

import me.kright.gametools.mathutil.MathUtil

/** Where one kind of ground goes over into another, for the picture and for [[Land.at]] alike.
 *
 * @param sandTo      metres over the water
 * @param woodsTo     the height where crowns end
 * @param heathFrom   the height where turf goes over into heath
 * @param snowFrom    the height; `Double.PositiveInfinity` for none
 * @param rockFrom    the slope where nothing holds on, radians
 * @param crownsFrom  metres from the edge of a road, a bridge or a [[Plot]] to the first trunks
 * @param crownsWhole metres from the edge to where the wood is as dense as the land asks for */
final case class GroundLimits(sandTo: Double = 1.3, woodsTo: Double = 285, heathFrom: Double = 205, snowFrom: Double = 420, rockFrom: Double = 0.64, crownsFrom: Double = 2.5, crownsWhole: Double = 9) derives CanEqual {
  require(crownsFrom >= 0 && crownsFrom < crownsWhole && crownsWhole <= GroundLimits.told, s"crowns from $crownsFrom m beside a road, all of them from $crownsWhole m: from 0 to ${GroundLimits.told} m, the second farther than the first")
  /** `y` of the normal on that slope */
  val rockUnder: Double = Math.cos(rockFrom)

  /** crowns are kept off roads, water, cliffs and heights
   *
   * @param wanted   what the land asks for
   * @param up       `y` of the normal
   * @param fromEdge metres to the nearest edge of a road, a bridge or a plot */
  def cover(wanted: Double, height: Double, up: Double, fromEdge: Double, water: Double): Double = {
    if (height < water + 1.2 || height > woodsTo + 45) 0
    else MathUtil.clamp(wanted)(0, 1) * MathUtil.smoothStep(crownsFrom, crownsWhole, fromEdge) * MathUtil.smoothStep(1.2, 3, height - water) * MathUtil.smoothStep(woodsTo + 45, woodsTo - 45, height) *
      MathUtil.smoothStep(rockUnder - 0.08, rockUnder + 0.04, up)
  }

  /** beside the roads */
  def kind(height: Double, up: Double, cover: Double, water: Double): GroundKind = {
    if (height > snowFrom && up > GroundLimits.snowSlides) GroundKind.Snow
    else if (height < water + sandTo) GroundKind.Sand
    else if (up < rockUnder) GroundKind.Rock
    else if (height > heathFrom) GroundKind.Heath
    else if (cover > GroundLimits.litterFrom) GroundKind.Litter
    else GroundKind.Turf
  }
}


object GroundLimits {
  /** metres within which a land tells how far a road, a bridge or a plot is */
  private[nature] inline val told = 12.0
  /** `y` of the normal under which no snow stays */
  private[nature] inline val snowSlides = 0.69
  /** the cover under which more litter than grass is seen */
  private[nature] inline val litterFrom = 0.75
}
