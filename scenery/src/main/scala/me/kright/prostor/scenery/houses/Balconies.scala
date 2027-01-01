package me.kright.prostor.scenery.houses

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.LinearColor
import me.kright.prostor.region.GroundPoint
import me.kright.prostor.scenery.RoofStuff

/** One over another at some bays of a wall, on every floor but the ground one. */
final class Balconies(mesh: HouseMesh, chance: HouseChance, wall: LinearColor) {
  private val front = {
    val c = chance.of(60)
    val color = if (c < 0.35) wall * 0.8 else if (c < 0.55) LinearColor(0.20, 0.24, 0.27) else if (c < 0.75) LinearColor(0.42, 0.40, 0.36) else if (c < 0.88) LinearColor(0.26, 0.15, 0.09) else LinearColor(0.10, 0.10, 0.10)
    HouseCode.of(RoofStuff.Paint, color, chance.number)
  }
  private val slab = HouseCode.of(RoofStuff.Concrete, LinearColor(0.32, 0.31, 0.29), chance.number)
  private val panes = HouseCode.of(RoofStuff.Panes, RoofStuff.Panes.color, chance.number)
  private val glazed = if (chance.of(61) < 0.5) 0.0 else 0.5
  private val isWide = chance.of(62) < 0.4

  /** @param from  where the wall begins, y over the sea at the foot of its windows
   * @param first the bay there, in the count of the layout
   * @param least metres over the foot where nothing covers the wall
   * @param share of the bays that have them */
  def add(from: Pga3dPoint, to: Pga3dPoint, first: Double, code: HouseCode, least: Double, share: Double): Unit = {
    val way = GroundPoint(to.x - from.x, to.z - from.z)
    val along = way * (1 / Math.max(way.length, 1e-6))
    val ground = code.storey * code.foot.height
    val last = first + way.length / code.bay
    val step = if (isWide) 2 else 1
    for (bay <- Math.ceil(first - 0.01).toInt until Math.floor(last + 0.01).toInt by step if chance.of(7000 + bay) < share && bay + step <= last + 0.01) {
      val length = code.bay * step - 0.35
      val middle = along * ((bay + 0.5 * step - first) * code.bay) + along.right * (0.5 * Balconies.depth)
      for (floor <- 1 until code.floors) {
        val y = ground + (floor - 1) * code.storey
        if (y > least) {
          val at = Pga3dPoint(from.x + middle.x, from.y + y - 0.12, from.z + middle.z)
          mesh.boxBeforeWall(front, slab, at, along, length, Balconies.depth, 1.15, hasFloor = true)
          if (chance.of(9000 + bay * 131 + floor) < glazed) mesh.boxBeforeWall(panes, slab, Pga3dPoint(at.x, at.y + 1.15, at.z), along, length, Balconies.depth, code.storey - 1.3, hasFloor = false)
        }
      }
    }
  }
}


private object Balconies {
  private val depth = 1.15
}
