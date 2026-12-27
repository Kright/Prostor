package me.kright.prostor.scene.cull

import me.kright.prostor.view.{HdrPicture, ViewGroup}
import me.kright.prostor.scene.gpu.ScratchBuffer
import me.kright.prostor.scene.SceneDraws
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice}

import scala.collection.immutable.ArraySeq

/** What some displays keep from frame to frame, so that they draw nothing that is behind other things: what the last frame has shown. It decides what is drawn first,
 * and never what is seen. */
private[scene] final class DisplayCover(picture: HdrPicture, groups: ArraySeq[ViewGroup])(using VulkanDevice) extends AutoCloseable {
  /** of the last frame */
  private var last = groups
  private var knownGroups = 0

  /** filled anew in each frame */
  val pyramid: DepthPyramid = new DepthPyramid(groups)
  /** as [[SceneDraws.seen]] of the last frame, with as many lists */
  val shown: ScratchBuffer[Int] = new ScratchBuffer("scene/shown")
  shown.reserve(1)

  /** of 64 objects, that [[shown]] tells of; others were not there, or nobody knows */
  def groupCount: Int = knownGroups

  def isOf(picture: HdrPicture, groups: ArraySeq[ViewGroup]): Boolean =
    (picture eq this.picture) && groups.length == last.length && DisplayCover.areSame(groups, last)

  /** whether [[shown]] is of these very eyes */
  def isFrameOf(picture: HdrPicture, groups: ArraySeq[ViewGroup]): Boolean = (picture eq this.picture) && groups == last && knownGroups > 0

  def isDone: Boolean = picture.depth.isClosed

  /** after `draws` have all that is seen */
  def keep(list: VulkanCommandList, draws: SceneDraws): Unit = {
    val count = draws.seenWords
    list.copy(draws.seen.buffer.slice(0, count), shown.reserve(draws.seenRoom).slice(0, count))
    knownGroups = ObjectGroups.countFor(draws.selection.objectCount)
    last = draws.groups
  }

  override def close(): Unit = {
    pyramid.close()
    shown.close()
  }
}


private[scene] object DisplayCover {
  private def areSame(some: ArraySeq[ViewGroup], others: ArraySeq[ViewGroup]): Boolean = {
    var i = 0
    while (i < some.length && isSame(some(i), others(i))) i += 1
    i == some.length
  }

  private def isSame(one: ViewGroup, other: ViewGroup): Boolean =
    one.x == other.x && one.y == other.y && one.width == other.width && one.height == other.height && one.cameras.length == other.cameras.length
}
