package me.kright.prostor.region

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.CellRange
import me.kright.prostor.region.ListedCells.line

import scala.collection.immutable.ArraySeq

/** Four cells of level land at 10 m, a street along x through their middle, a river with a bridge of that street over it. */
object GroundTown {
  val land = 10.0
  /** two that touch, one on stilts, one over the border of two cells */
  val (first, second, onStilts, onBorder) = (house(1, 20, 20, 34, 31), house(2, 34, 20, 48, 31), house(3, 60, 20, 70, 30).copy(minHeight = 3), house(4, -7, 60, 7, 70))
  val post: RegionSolid = RegionSolid(Pga3dPoint(0, land, 40), radius = 0.2, height = 5)

  def region: Region = {
    def street(from: Double, to: Double, bridge: BridgeStructure | Null = null): Street = Street.of(line((from, 0), (to, 0)), StreetKind.Secondary, width = 9, bridge = bridge)
    Region.of("town of the ground",
      streets = ArraySeq(street(-500, 280), street(280, 380, BridgeStructure.Beams), street(380, 499)),
      buildings = ArraySeq(first, second, onStilts, onBorder),
      waters = ArraySeq(RegionWater.of(GroundShape.rectangle(300, -500, 360, 499), WaterKind.River)),
      rows = ArraySeq(RegionRow.of(line((-100, 50), (-60, 50)), RowKind.Wall, height = 2)),
      ground = _ => land)
  }

  val cells: CellRange = CellRange(-1, -1, 0, 0, RegionCell.side)

  def solids(cell: RegionCell): ArraySeq[RegionSolid] = if (cell.square.contains(post.foot.x, post.foot.z)) ArraySeq(post) else ArraySeq.empty

  private def house(id: Long, west: Double, north: Double, east: Double, south: Double): Building =
    Building.of(GroundShape.rectangle(west, north, east, south), height = 9, levels = 3, kind = BuildingKind.Apartments, roof = RoofShape.Flat, id = id)
}
