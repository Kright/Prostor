package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dVector

/** What [[Land.at]] tells of a place: made once by who asks, and used again. */
final class LandPoint {
  /** metres */
  var height = 0.0
  var normalX, normalZ = 0.0
  /** 1 where the ground is level, 0.7 on a slope of 45 degrees */
  var normalY = 1.0
  var kind: GroundKind = GroundKind.Turf
  /** metres to the edge of the nearest road, below zero on it; infinity if none is within some 12 m */
  var fromRoad = Double.PositiveInfinity
  /** 0 to 1, how much of the ground crowns hide */
  var cover = 0.0

  def normal: Pga3dVector = Pga3dVector(normalX, normalY, normalZ)
}
