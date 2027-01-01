package me.kright.prostor.scenery.around

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.loading.{PartModel, WorldPart}
import me.kright.prostor.model.{CellRange, LinearColor, Model, Node, WorldCell}
import me.kright.prostor.region.surface.Sheet
import me.kright.prostor.scenery.streets.StreetMaterials
import org.locationtech.jts.geom.Envelope

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** The open sea of a whole world of squares as one mesh, some triangles for each square of it, and on to where nobody sees its end. */
object SeaSheet {
  /** null where there is no sea
   *
   * @param widest the widest squares that there are
   * @param least  metres along a side: narrower squares have their own water */
  def of(widest: CellRange, least: Double)(isOpenSea: WorldCell => Boolean): WorldPart | Null = {
    val seas = ArrayBuffer[Envelope]()

    def find(square: WorldCell): Unit =
      if (isOpenSea(square)) seas ++= grown(square, widest)
      else if (square.side > least) square.cells(square.side / 2).foreach(find)

    widest.cells.foreach(find)
    if (seas.isEmpty) null else {
      val box = Pga3dAABB(Pga3dPoint(seas.map(_.getMinX).min, level - 1, seas.map(_.getMinY).min), Pga3dPoint(seas.map(_.getMaxX).max, level + 1, seas.map(_.getMaxY).max))
      WorldPart("the open sea", box, PartModel()(Model(new Node("sea", parts = sheetOf(seas).parts("sea", StreetMaterials.stillWater)))))
    }
  }

  /** the square, and beyond the border of the world as wide a strip */
  private def grown(square: WorldCell, widest: CellRange): ArraySeq[Envelope] = {
    val columns = ArraySeq((square.west - over, square.side + 2 * over)) ++ Option.when(square.west == widest.west)((square.west - far, far)) ++ Option.when(square.east == widest.east)((square.east, far))
    val rows = ArraySeq((square.north - over, square.side + 2 * over)) ++ Option.when(square.north == widest.north)((square.north - far, far)) ++ Option.when(square.south == widest.south)((square.south, far))
    for ((x, width) <- columns; (z, depth) <- rows) yield new Envelope(x, x + width, z, z + depth)
  }

  private def sheetOf(seas: ArrayBuffer[Envelope]): Sheet = {
    val sheet = new Sheet(0, 0)
    for (sea <- seas) {
      val corners = for ((x, z) <- ArraySeq((sea.getMinX, sea.getMinY), (sea.getMinX, sea.getMaxY), (sea.getMaxX, sea.getMaxY), (sea.getMaxX, sea.getMinY))) yield sheet.vertex(x, level, z, up, 0, 0, LinearColor.white)
      sheet.triangle(corners(0), corners(1), corners(2))
      sheet.triangle(corners(0), corners(2), corners(3))
    }
    sheet
  }

  /** metres over the sea: under the water of the squares beside it, which it goes under so far that no crack is seen */
  private inline val level = -0.1
  private inline val over = 15.0
  private inline val far = 1_000_000.0
  private val up = Pga3dVector(0, 1, 0)
}
