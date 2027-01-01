package me.kright.prostor.scenery

import me.kright.prostor.loading.{PartModel, PartThing}
import me.kright.prostor.model.*
import me.kright.prostor.region.RegionCell

import scala.collection.immutable.ArraySeq

/** a box for each cell, and an error for some */
class BoxLayer(fails: (WorldCell, CellDetail) => Boolean = (_, _) => false) extends SceneryLayer {
  override def key: String = "test"

  override def things(cell: RegionCell, detail: CellDetail): ArraySeq[PartThing] = {
    if (fails(cell.square, detail)) throw new IllegalStateException("a roof without a house")
    boxOf(cell.square)
  }

  override def wide(square: WideSquare): ArraySeq[PartThing] = boxOf(square.square)

  private def boxOf(square: WorldCell): ArraySeq[PartThing] = {
    val half = 0.3 * square.side
    ArraySeq(PartModel(Placement.at(square.middleX, 0, square.middleZ))(Model(Node("box", parts = ArraySeq(MeshPart(SolidMesh.box("box", -half, 0, -half, half, 20, half), Material("box")))))))
  }
}
