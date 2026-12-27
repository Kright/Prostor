package me.kright.prostor.light.shadow

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.vulkan.struct.{GpuStruct, Pad}

/** A [[LampMap]] as `lamp_shadow` reads it; lengths in metres, places from the origin of the frame. Each lamp has two in `LampList.maps`, that of its map and the
 * one of the map whose place that takes.
 *
 * @param near   where the depth begins, `far` where it ends
 * @param right  of the one face, as `down`
 * @param texelsX of a face, for a unit of the tangent of the angle from the axis to the right, `texelsY` down
 * @param faces  1 or 6; 0 for a lamp that has no map and shines through all, [[LampMapRow.dark]] for one that waits for its first
 * @param before the row of the map whose place this one takes, -1 for none; `share` of the light is still by that one
 * @param boxes  the row in `LampList.boxMaps` of a map of this lamp for a precise box, -1 for none; its `before` is the row of the next one
 * @param box    of such a map, where in `LampList.boxes`
 * @param middleX the column of a face that the axis goes through, `middleY` the row: texels from its corner */
private[light] final case class LampMapRow(from: Pga3dVector, near: Float, right: Pga3dVector, far: Float, down: Pga3dVector, texelsX: Float,
                                           faces: Int, before: Int, share: Float, tile0: Int, tile1: Int, tile2: Int, tile3: Int, tile4: Int, tile5: Int,
                                           boxes: Int, box: Int, texelsY: Float, middleX: Float, middleY: Float, pad: Pad[8] = Pad()) derives GpuStruct


private[light] object LampMapRow {
  inline val dark = -1

  /** x and y in tiles of the least side, the level, the texture */
  def tile(tile: ShadowTile, texture: Int): Int = {
    tile.x / ShadowTile.leastSide | tile.y / ShadowTile.leastSide << ShadowTile.pageLevel | tile.level << 2 * ShadowTile.pageLevel | texture << 2 * ShadowTile.pageLevel + ShadowTile.levelBits
  }
}
