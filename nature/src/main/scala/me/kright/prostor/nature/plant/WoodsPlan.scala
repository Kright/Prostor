package me.kright.prostor.nature.plant

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.nature.scatter.{ScatterBlocks, ScatterCells, ScatterLayer}
import me.kright.prostor.nature.{Land, LandPoint, Plant, PlantKind, WoodsLook}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Where what stands, by a look alone: for any thread. */
private[nature] final class WoodsPlan(land: Land, val look: WoodsLook) {
  import WoodsPlan.*

  /** trees, then low plants; of those that there are */
  val layers: ArraySeq[(kinds: ArraySeq[PlantKind], layer: ScatterLayer)] = {
    val all = look.kinds.map(_._2).sum
    for (isLow <- ArraySeq(false, true); kinds = look.kinds.filter(_._1.isLow == isLow) if kinds.nonEmpty) yield {
      val cells = new ScatterCells(if (isLow) look.spacing / lowCloser else look.spacing, look.seed + (if (isLow) 7919 else 0))
      val rule = new PlantRule(kinds, isLow, share = kinds.map(_._2).sum / all, look.seed)
      (kinds.map(_._1), new ScatterLayer(land, cells, if (isLow) look.end / 7 else look.end, rule))
    }
  }

  val blocks: ScatterBlocks[Plant] = new ScatterBlocks(side = trees * look.spacing)(plantsOf)

  private def plantsOf(column: Int, row: Int): Array[Plant] = {
    val found = ArrayBuffer.empty[Plant]
    val point = new LandPoint
    for ((kinds, layer) <- layers) {
      val cells = layer.cells
      val across = Math.rint(blocks.side / cells.spacing).toInt
      for (i <- column * across until (column + 1) * across; k <- row * across until (row + 1) * across) {
        val model = layer.modelAt(i, k, point)
        if (model >= 0) found += new Plant(kinds(model / PlantRule.shapes), Pga3dPoint(cells.x(i, k), point.height, cells.z(i, k)), cells.yaw(i, k), cells.scale(i, k))
      }
    }
    found.toArray
  }
}


private[nature] object WoodsPlan {
  /** along the side of a block */
  private inline val trees = 8
  /** so many times closer low plants stand; a block has whole cells of them too */
  private inline val lowCloser = 1.5
}
