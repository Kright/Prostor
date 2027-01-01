package me.kright.prostor.nature.stone

import me.kright.gametools.mathutil.MathUtil.smoothStep
import me.kright.prostor.nature.scatter.ScatterRule
import me.kright.prostor.nature.{GroundKind, LandPoint, Noise}

/** They lie in heaps, and where the ground is hard. */
private[nature] final class StoneRule(density: Double, water: Double, seed: Int) extends ScatterRule {
  override def modelAt(x: Double, z: Double, point: LandPoint, luck: Double, choice: Double): Int = {
    val ofKind = point.kind match {
      case GroundKind.Rock => 0.5
      case GroundKind.Heath => 0.22
      case GroundKind.Sand => 0.10
      case GroundKind.Turf | GroundKind.Litter => 0.035
      case GroundKind.Snow => 0.02
      case _ => 0.0
    }
    if (luck >= 2.5 * density * ofKind) return -1

    val heap = smoothStep(-0.1, 0.55, Noise.octaves(x / 34 + seed, z / 34, 2))
    val chance = density * ofKind * (0.15 + 2.35 * heap) * smoothStep(1.5, 4, Math.min(point.fromRoad, point.fromPlot))
    if (luck >= chance || point.height < water - 3) -1
    else StoneShape.numberOf(choice)
  }
}
