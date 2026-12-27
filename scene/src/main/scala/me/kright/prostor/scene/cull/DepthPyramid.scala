package me.kright.prostor.scene.cull

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.view.ViewGroup
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** The farthest depths of some displays: a texel of the level `i` is of 2^(i + 1) pixels each way, counted from the top left corner of its display. Each eye of
 * each display has a layer. */
private[scene] final class DepthPyramid(groups: ArraySeq[ViewGroup])(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope

  val image: VulkanImage = {
    def padded(pixels: Int): Int = Math.ceilDiv(pixels, DepthPyramid.coarsest) * DepthPyramid.coarsest / 2

    scope.addOrCloseScope(new VulkanImage(VulkanImageInfo("scene/pyramid", VulkanFormat.R32Float, padded(groups.map(_.width).max), padded(groups.map(_.height).max),
      mipLevels = DepthPyramid.levels, layers = groups.map(_.cameras.size).sum, storage = true)))
  }

  /** by layer and level */
  val parts: ArraySeq[ArraySeq[VulkanImageView]] = scope.closeOnFailure {
    ArraySeq.tabulate(image.arrayLayers, DepthPyramid.levels)((layer, level) => image.view(mips = level to level, layers = layer to layer))
  }

  override def close(): Unit = scope.close()
}


private[scene] object DepthPyramid {
  inline val levels = 8
  /** pixels of a texel of the last level, each way */
  inline val coarsest = 1 << levels
}
