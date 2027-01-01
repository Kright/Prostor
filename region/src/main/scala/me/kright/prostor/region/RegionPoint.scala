package me.kright.prostor.region

import me.kright.gametools.pga3d.Pga3dVector

/** What [[RegionGround.floorAt]] tells of a place: made once by who asks, and used again. */
final class RegionPoint {
  /** metres over the sea, of what carries: in water of its bed */
  var height = 0.0
  var normalX, normalZ = 0.0
  /** 1 where it is level */
  var normalY = 1.0
  /** null where nobody knows: beyond the region, and before a cell is read */
  var kind: RegionGroundKind | Null = null
  /** metres of water over [[height]] */
  var water = 0.0
  /** whether it is the deck of a bridge */
  var isBridge = false

  def normal: Pga3dVector = Pga3dVector(normalX, normalY, normalZ)
}
