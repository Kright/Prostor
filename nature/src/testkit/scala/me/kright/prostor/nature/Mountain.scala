package me.kright.prostor.nature

import me.kright.gametools.mathutil.MathUtil.smoothStep
import me.kright.gametools.pga3d.Pga3dPoint

import scala.collection.immutable.ArraySeq

/** A wooded mountain over a river, with a road along the one and up the other: what `WoodsLook.belts` is looked at on. */
object Mountain {
  /** where its woods end, metres over the river */
  val top: Double = 430

  /** `z` of the middle of the river */
  def river(x: Double): Double = -950 + 150 * Math.sin(x / 400) + 50 * Math.sin(x / 150 + 1)

  def height(x: Double, z: Double): Double = {
    val bank = Math.abs(z - river(x))
    val plain = 7 + 9 * Noise.octaves(x / 260 + 3, z / 260, 4)
    val near = smoothStep(2700, 200, Math.hypot(0.75 * x, z - 1100) + 200 * Noise.octaves(x / 700, z / 700, 3))
    val crests = Noise.ridges(x / 1500 + 0.35, z / 1500 + 0.2, 4)
    Noise.mix(Noise.mix(-3, 3.2, smoothStep(12, 30, bank)), plain + 560 * near * (0.45 + 0.6 * crests), smoothStep(50, 480, bank)) + 0.1 * Noise.octaves(x / 4.1, z / 4.1, 2)
  }

  val land: Land = Land(height, water = 0, cover = (x, z) => Math.max(smoothStep(-0.35, -0.1, Noise.octaves(x / 330, z / 330, 3)), 0.01), limits = GroundLimits(woodsTo = top, heathFrom = 420, snowFrom = 640))
    .withRoads(Road.asphalt(Array(Pga3dPoint(-1700, 0, -700), Pga3dPoint(-900, 0, -760), Pga3dPoint(-300, 0, -850), Pga3dPoint(200, 0, -640), Pga3dPoint(620, 0, -250), Pga3dPoint(420, 0, 60), Pga3dPoint(-150, 0, 20), Pga3dPoint(-520, 0, 260), Pga3dPoint(-300, 0, 520)), width = 6))

  val woods: WoodsLook = WoodsLook.belts(foot = 0, top, water = 0)
}
