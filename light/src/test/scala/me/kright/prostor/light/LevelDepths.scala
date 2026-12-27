package me.kright.prostor.light

import me.kright.prostor.light.sun.{BlockSet, SunLevel}
import me.kright.prostor.scene.ShadowImage
import me.kright.prostor.vulkan.VulkanDevice
import me.kright.prostor.vulkan.VulkanTestPictures.read

import java.lang.foreign.{MemorySegment, ValueLayout}

/** The texels of a level as shaders read them: what is shown where things move, what stands elsewhere.
 *
 * @param texels by the row and column of the image, 0 to 65535 */
final class LevelDepths(val side: Int, val texels: Array[Int]) {
  /** those covered in one of the two that nothing like it is near, in the other
   *
   * @param around texels along each side
   * @param steps  of depth */
  def missing(other: LevelDepths, around: Int, steps: Int): Int = {
    def isNear(x: Int, y: Int, depth: Int): Boolean = {
      var found = false
      for (dy <- -around to around; dx <- -around to around; if !found) {
        val there = other.texels(Math.floorMod(y + dy, side) * side + Math.floorMod(x + dx, side))
        found = Math.abs(there - depth) <= steps
      }
      found
    }

    texels.indices.count(i => texels(i) != other.texels(i) && !isNear(i % side, i / side, texels(i)))
  }

  def covered: Int = texels.count(_ > 0)
}


object LevelDepths {
  def of(level: SunLevel)(using VulkanDevice): LevelDepths = {
    val still = depths(level.map.image)
    val shown = level.shown
    if (shown != null && level.movingRight > 0) {
      val moving = depths(shown)
      val map = level.map
      for (i <- level.movingTop until level.movingBottom; k <- level.movingLeft until level.movingRight) {
        val (x, y) = ((map.seamX + k) % map.blocks * BlockSet.texels, (map.seamY + i) % map.blocks * BlockSet.texels)
        for (row <- y until y + BlockSet.texels) System.arraycopy(moving, row * map.side + x, still, row * map.side + x, BlockSet.texels)
      }
    }
    new LevelDepths(level.map.side, still)
  }

  private def depths(image: ShadowImage)(using VulkanDevice): Array[Int] = {
    MemorySegment.ofArray(read(image.image.whole)).toArray(ValueLayout.JAVA_SHORT_UNALIGNED).map(_ & 0xffff)
  }
}
