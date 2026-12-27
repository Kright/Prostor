package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.StreamMemory

import java.lang.foreign.ValueLayout.JAVA_FLOAT
import java.lang.foreign.{Arena, MemorySegment}
import java.util.Arrays
import scala.collection.immutable.ArraySeq

/**
 * How far the normals under a texel of a normal map spread, as what they add to α² of the lobe, where α is the square of roughness.
 *
 * @param levels of the map's mips from level 1 on, a `Float` a texel; under a texel of level 0 there is one normal and no spread
 */
final class NormalVariance(val width: Int, val height: Int, val levels: ArraySeq[MemorySegment]) {
  def levelWidth(level: Int): Int = Math.max(width >> level, 1)

  def levelHeight(level: Int): Int = Math.max(height >> level, 1)

  def write(meanLengths: Array[Float], level: Int, y: Int): Unit =
    if (level > 0) {
      val row = rowOffset(level, y)
      for (x <- FastRange(levelWidth(level))) {
        levels(level - 1).set(JAVA_FLOAT, row + x * 4L, NormalVariance.ofMeanLength(meanLengths(x)))
      }
    }

  /** Fills `row` with row `y` of a map of another size over the same surface, from the level nearest to it. */
  def read(mapWidth: Int, mapHeight: Int, y: Int, row: Array[Float]): Unit = {
    val level = nearestLevel(mapWidth, mapHeight)
    if (level == 0) {
      Arrays.fill(row, 0, mapWidth, 0f)
    } else {
      val from = rowOffset(level, (y.toLong * levelHeight(level) / mapHeight).toInt)
      val texels = levelWidth(level)
      if (texels == mapWidth) {
        MemorySegment.copy(levels(level - 1), JAVA_FLOAT, from, row, 0, mapWidth)
      } else {
        for (x <- FastRange(mapWidth)) row(x) = levels(level - 1).get(JAVA_FLOAT, from + x.toLong * texels / mapWidth * 4L)
      }
    }
  }

  private def nearestLevel(mapWidth: Int, mapHeight: Int): Int = {
    val texelsUnderOne = width.toDouble * height / (mapWidth.toDouble * mapHeight)
    Math.clamp(Math.round(Math.log(texelsUnderOne) / Math.log(4)), 0, levels.size)
  }

  private def rowOffset(level: Int, y: Int): Long = y * (levelWidth(level) * 4L)
}

object NormalVariance {
  given CanEqual[NormalVariance | Null, Null] = CanEqual.derived

  def allocate(width: Int, height: Int)(using Arena): NormalVariance =
    NormalVariance(width, height, ArraySeq.tabulate(MipChain.levelCount(width, height) - 1) { i =>
      StreamMemory.allocate(Math.max(width >> i + 1, 1) * Math.max(height >> i + 1, 1), JAVA_FLOAT.byteSize.toInt)
    })

  // the fourth root of a rounding error is seen on a mirror
  private val lengthOfEqualNormals = 1f - 1e-6f

  /** `2/κ` of the von Mises–Fisher lobe whose mean normal is `r` long (Karis 2018). */
  def ofMeanLength(r: Float): Float =
    if (r >= lengthOfEqualNormals) 0f else 2f * (1f - r * r) / (3f * r - r * r * r)
}
