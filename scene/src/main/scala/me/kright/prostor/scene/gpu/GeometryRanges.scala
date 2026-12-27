package me.kright.prostor.scene.gpu

import me.kright.prostor.scene.GeometrySize

/** What one mesh has taken of a [[GeometryPool]]. */
private[scene] final case class GeometryRanges(size: GeometrySize, firstVertex: Int, firstWord: Int, firstVersion: Int) {
  /** `size` without the versions, which a mesh keeps while its vertices and indices change */
  def streams: GeometryRanges = copy(size = size.copy(versions = 0))
}
