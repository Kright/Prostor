package me.kright.prostor.region

import me.kright.prostor.model.{LinearColor, Material, Model, Node, Placement}
import me.kright.prostor.region.surface.{CellSurface, Sheet, StreetMarks}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** All that lies flat in a cell as triangles, counted from its middle at the level of the sea: carriageways with kerbs, pavements, yards, fields, bridges, water, paint and rails.
 *
 * @param bridges one for each, with its rails, piers and underside */
final class RegionSurface private(cell: RegionCell, val ground: Sheet, val water: Sheet, val bridges: ArraySeq[Sheet], val paint: Sheet, val rails: Sheet) {
  /** where a [[model]] of it stands */
  def place: Placement = Placement.at(cell.square.middleX, 0, cell.square.middleZ)

  /** In any materials, one for each cover that is there; uv are metres. The colours of vertices are white but for yellow paint and a few tints.
   *
   * @param water of all water; it is flat */
  def model(cover: GroundCover => Material, water: Material)(using Arena): Model = {
    val solid = ("ground" +: bridges.indices.map(i => s"bridge $i")).zip(ground +: bridges).flatMap((name, sheet) => sheet.partsByCover(name, cover))
    val marks = paint.partsByCover("paint", cover) ++ rails.partsByCover("rails", cover)
    Model(new Node("surface", parts = solid.to(ArraySeq) ++ this.water.parts("water", water) ++ marks))
  }
}


object RegionSurface {
  /** A tenth of a second and more in a town: beside the loop.
   *
   * @param custom of paint; as in the land where the cell is
   * @param isNear with kerbs, sleepers and corners that are round, 100 000 triangles in a town; else a quarter of them */
  def of(cell: RegionCell, custom: PaintCustom, isNear: Boolean): RegionSurface = {
    val surface = new CellSurface(cell, isNear)
    val marks = new StreetMarks(cell, custom, isNear)
    marks.lay(surface.plan, surface.ground)
    for (bridge <- surface.bridges) marks.lay(bridge.ground, bridge.surface)
    new RegionSurface(cell, surface.ground.solid, surface.ground.water, surface.bridges.map(_.solid), marks.paint, marks.rails)
  }

  def of(cell: RegionCell): RegionSurface = of(cell, PaintCustom.at(cell.place), isNear = true)
}
