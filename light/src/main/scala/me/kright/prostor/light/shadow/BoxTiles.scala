package me.kright.prostor.light.shadow

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.vulkan.VulkanDevice

import scala.collection.mutable.ArrayBuffer

/** The room that the maps of [[PreciseBoxes]] share: first it is shared out by [[fit]], then the maps take their tiles. */
private[light] final class BoxTiles(pages: Int)(using VulkanDevice) extends AutoCloseable {
  val atlas = new ShadowAtlas("shadows/boxes", pages)
  /** of this list, for want of room: maps of a half of the side they want, and those that are not there */
  var smaller, withoutMap = 0
  private var texelsLeft = 0L

  /** once a list */
  def begin(): Unit = {
    smaller = 0
    withoutMap = 0
    atlas.retry()
    texelsLeft = atlas.tiles.texels
  }

  /** @return the side of a map that wants `side`, by the room that is left */
  def fit(side: Int): Int = {
    val most = Math.min(side, atlas.mostSide)
    val whole = most.toLong * most
    val fitting = if (whole <= texelsLeft) most else if (whole / 4 <= texelsLeft && most > ShadowTile.leastSide) most / 2 else 0
    if (fitting == 0) withoutMap += 1 else if (fitting < side) smaller += 1
    texelsLeft -= fitting.toLong * fitting
    fitting
  }

  def give(map: BoxMap): Unit = if (map.tileSide > 0) atlas.give(map.give())

  /** gives those without a tile the one they are to have, the largest first
   *
   * @return whether there was room for all: holes may be in the way */
  def takeAll(maps: ArrayBuffer[? <: BoxMap]): Boolean = {
    var isAll = true
    var side = ShadowTile.largeSide
    while (side >= ShadowTile.leastSide) {
      for (i <- FastRange(maps.length)) {
        val map = maps(i)
        if (map.side == side && map.tileSide == 0) {
          if (atlas.hasRoom(side)) map.take(atlas.take(side))
          else if (side > atlas.mostSide) map.side = side / 2
          else isAll = false
        }
      }
      side /= 2
    }
    isAll
  }

  /** those that have found no tile are left to the common maps */
  def dropWithout(maps: ArrayBuffer[? <: BoxMap]): Unit = {
    var i = 0
    while (i < maps.length) {
      if (maps(i).tileSide > 0) i += 1
      else {
        maps.remove(i)
        withoutMap += 1
      }
    }
  }

  override def close(): Unit = atlas.close()
}
