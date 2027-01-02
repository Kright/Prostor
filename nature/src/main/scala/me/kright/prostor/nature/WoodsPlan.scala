package me.kright.prostor.nature

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.mathutil.MathUtil.smoothStep
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.LinearColor
import me.kright.prostor.nature.plant.PlantRule
import me.kright.prostor.nature.scatter.{ScatterBlocks, ScatterCells, ScatterLayer}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Where which trees and bushes stand on a [[Land]]. It is counted from the two alone, without an app and a card: a server, a test and the [[Woods]] that are drawn have the same ones. For any thread. */
final class WoodsPlan(val land: Land, val look: WoodsLook = WoodsLook()) {
  import WoodsPlan.*

  private val trees = new PlantRule(look, isLow = false)

  /** trees, then low plants; of those that there are */
  private[nature] val layers: ArraySeq[(kinds: ArraySeq[PlantKind], layer: ScatterLayer)] = {
    for (isLow <- ArraySeq(false, true) if look.kinds.exists(_._1.isLow == isLow)) yield {
      val cells = new ScatterCells(if (isLow) look.spacing / lowCloser else look.spacing, look.seed + (if (isLow) 7919 else 0))
      val rule = if (isLow) new PlantRule(look, isLow) else trees
      (rule.kinds, new ScatterLayer(land, cells, if (isLow) look.end / 7 else look.end, rule, look.detail))
    }
  }

  private[nature] val blocks: ScatterBlocks[Plant] = new ScatterBlocks(side = across * look.spacing)(plantsOf)

  /** the mean colour of the crowns of trees from afar, each kind by the ground that it covers; null where none grow */
  private[nature] val crowns: LinearColor | Null = {
    val trees = look.kinds.filter(!_._1.isLow)
    val covered = trees.map((kind, share) => share * kind.crownRadius * kind.crownRadius)
    def mean(number: PlantKind => Double): Double = trees.indices.map(i => number(trees(i)._1) * covered(i)).sum / covered.sum
    if (trees.isEmpty) null else LinearColor(mean(_.leafColor.r), mean(_.leafColor.g), mean(_.leafColor.b)) * amongPointed(mean(kind => if (kind.habit == PlantHabit.Spruce) 1 else 0))
  }

  /** What the crowns of trees are around a place: red, green and blue of [[crowns]] there, and the share of the light under a whole cover that they keep from the ground, 0 where no kind grows.
   *
   * @param point is told of the place */
  private[nature] def crownsAt(x: Double, z: Double, point: LandPoint, to: Array[Double]): Unit = {
    land.at(x, z, point)
    java.util.Arrays.fill(to, 0.0)
    var covered, pointed = 0.0
    var i = 0
    while (i < trees.kinds.length) {
      val kind = trees.kinds(i)
      val tall = trees.tall(i, x, z, point)
      val own = trees.weight(i, x, z, point) * Math.pow(tall * kind.crownRadius, 2)
      covered += own
      if (kind.habit == PlantHabit.Spruce) pointed += own
      to(0) += own * kind.leafColor.r
      to(1) += own * kind.leafColor.g
      to(2) += own * kind.leafColor.b
      to(3) += own * kind.shade * Math.min(tall, 1)
      i += 1
    }
    if (covered > 0) {
      val light = amongPointed(pointed / covered)
      for (k <- FastRange(3)) to(k) *= light / covered
      to(3) /= covered
    } else if (crowns != null) {
      to(0) = crowns.r
      to(1) = crowns.g
      to(2) = crowns.b
    }
  }

  /** What has its foot within `radius` metres, whatever the height, bushes too. */
  inline def near(x: Double, z: Double, radius: Double)(inline take: Plant => Unit): Unit = {
    blocks.around(x, z, radius) { plant =>
      val byX = plant.place.x - x
      val byZ = plant.place.z - z
      if (byX * byX + byZ * byZ <= radius * radius) take(plant)
    }
  }

  /** Out of the trunks of trees, for who walks: level, and no farther than the bark.
   *
   * @param radius of the one who walks, metres */
  def push(place: Pga3dPoint, radius: Double = 0.3): Pga3dPoint = {
    var x = place.x
    var z = place.z
    near(place.x, place.z, radius + (if (trees.isMarked) widest * PlantRule.tallest else widest)) { plant =>
      val least = radius + plant.trunkRadius
      val byX = x - plant.place.x
      val byZ = z - plant.place.z
      val far = Math.hypot(byX, byZ)
      if (far < least && !plant.kind.isLow && place.y < plant.place.y + plant.height && place.y > plant.place.y - 3) {
        x = if (far > 1e-9) plant.place.x + byX * least / far else plant.place.x + least
        z = if (far > 1e-9) plant.place.z + byZ * least / far else plant.place.z
      }
    }
    if (x == place.x && z == place.z) place else Pga3dPoint(x, place.y, z)
  }

  private def plantsOf(column: Int, row: Int): Array[Plant] = {
    val found = ArrayBuffer.empty[Plant]
    val point = new LandPoint
    for ((kinds, layer) <- layers) {
      val cells = layer.cells
      val count = Math.rint(blocks.side / cells.spacing).toInt
      for (i <- column * count until (column + 1) * count; k <- row * count until (row + 1) * count) {
        val model = layer.modelAt(i, k, point)
        if (model >= 0) found += new Plant(kinds(model / PlantRule.shapes), Pga3dPoint(cells.x(i, k), point.height, cells.z(i, k)), cells.yaw(i, k), layer.scaleAt(i, k, model, point))
      }
    }
    found.toArray
  }
}


object WoodsPlan {
  /** metres that a trunk may have, before `tallAt` */
  private[nature] inline val widest = 1.5
  /** pointed crowns among their like hide each other's light
   *
   * @param share of them, by what they cover */
  private def amongPointed(share: Double): Double = 1 - 0.25 * smoothStep(0.5, 1, share)

  /** along the side of a block */
  private inline val across = 8
  /** so many times closer low plants stand; a block has whole cells of them too */
  private inline val lowCloser = 1.5
}
