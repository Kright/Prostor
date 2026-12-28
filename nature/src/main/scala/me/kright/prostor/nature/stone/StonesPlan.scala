package me.kright.prostor.nature.stone

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.nature.scatter.{ScatterBlocks, ScatterCells, ScatterLayer}
import me.kright.prostor.nature.{Land, LandPoint, Stone, StonesLook}

import scala.collection.mutable.ArrayBuffer

/** Where stones of one look lie, for any thread. */
private[nature] final class StonesPlan(land: Land, val look: StonesLook) {
  private val cells = new ScatterCells(look.spacing, look.seed)
  val layer = new ScatterLayer(land, cells, look.end, new StoneRule(look.density, land.water, look.seed))
  val blocks: ScatterBlocks[Stone] = new ScatterBlocks(side = StonesPlan.across * look.spacing)(stonesOf)

  private def stonesOf(column: Int, row: Int): Array[Stone] = {
    val found = ArrayBuffer.empty[Stone]
    val point = new LandPoint
    if (look.density > 0) for (i <- column * StonesPlan.across until (column + 1) * StonesPlan.across; k <- row * StonesPlan.across until (row + 1) * StonesPlan.across) {
      val model = layer.modelAt(i, k, point)
      if (model >= 0) found += new Stone(Pga3dPoint(cells.x(i, k), point.height, cells.z(i, k)), StoneShape.all(model).radius * cells.scale(i, k))
    }
    found.toArray
  }
}


private[nature] object StonesPlan {
  /** along the side of a block */
  private inline val across = 8
}
