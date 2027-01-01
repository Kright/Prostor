package me.kright.prostor.region.surface

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.LinearColor
import me.kright.prostor.region.*

/** What lies flat on the streets of a cell: paint, and rails with their sleepers.
 *
 * @param isNear false without sleepers and grooves */
final class StreetMarks(plan: RegionCell, custom: PaintCustom, isNear: Boolean) {
  val paint: Sheet = new Sheet(plan.square.middleX, plan.square.middleZ)
  val rails: Sheet = new Sheet(plan.square.middleX, plan.square.middleZ)
  private val groove = LinearColor(0.12, 0.12, 0.12)
  private val yellow = LinearColor(0.85, 0.50, 0.06)

  def lay(ground: GroundPlan, surface: CellGround): Unit = {
    val marks = RoadMarks.of(plan, ground.streets, custom)
    if (marks.nonEmpty) {
      val onStreets = new Drape(ground, surface, _ == RegionGroundKind.Roadway)
      for (mark <- marks) onStreets.lay(mark, paint, GroundCover.Paint.ordinal, 0, if (mark.isYellow) yellow else LinearColor.white)
    }
    if (ground.rails.nonEmpty) {
      val anywhere = new Drape(ground, surface, use => use != RegionGroundKind.Open && use != RegionGroundKind.Water)
      for (rail <- ground.rails) {
        if (!rail.isPaved && isNear) for (sleeper <- sleepers(rail)) anywhere.lay(sleeper, surface.solid, GroundCover.Concrete.ordinal, 0, LinearColor(0.55, 0.5, 0.45), over = 0.03)
        val over = if (rail.isPaved) 0.004 else 0.12
        for (band <- bands(rail, inside = 0, outside = 0.055)) anywhere.lay(band, rails, GroundCover.Rail.ordinal, 0, LinearColor.white, over)
        if (rail.isPaved && isNear) for (band <- bands(rail, inside = -0.045, outside = 0)) anywhere.lay(band, rails, GroundCover.Rail.ordinal, 0, groove, over)
      }
    }
  }

  /** along both rails, metres from the inner side of their heads */
  private def bands(rail: Rail, inside: Double, outside: Double): Iterator[RoadMark] = {
    val points = rail.line.points
    for (i <- Iterator.range(0, points.size - 1); side <- Iterator(-1, 1)) yield {
      val (a, b) = (rail.line.rightAt(i), rail.line.rightAt(i + 1))
      val (inner, outer) = (side * (rail.gauge / 2 + inside), side * (rail.gauge / 2 + outside))
      RoadMark(points(i) + a * inner, points(i + 1) + b * inner, points(i + 1) + b * outer, points(i) + a * outer, isYellow = false)
    }
  }

  private def sleepers(rail: Rail): Iterator[RoadMark] = {
    val points = rail.line.points
    for (i <- Iterator.range(0, points.size - 1); way = points(i + 1) - points(i); count = Math.round(way.length / 0.65).toInt; k <- Iterator.range(0, count)) yield {
      val at = points(i) + way * ((k + 0.5) / count)
      val aside = way.right * (1.25 / way.length)
      RoadMark.band(at - aside, at + aside, 0.12)
    }
  }
}
