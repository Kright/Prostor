package me.kright.prostor.scene.cull

import me.kright.prostor.view.{HdrPicture, ViewGroup}
import me.kright.prostor.vulkan.VulkanDevice

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** One for each set of displays that is drawn: a picture and rectangles in it. Any thread. */
private[scene] final class DisplayCovers(using VulkanDevice) extends AutoCloseable {
  /** the last used one is the last */
  private val all = ArrayBuffer[DisplayCover]()

  def take(picture: HdrPicture, groups: ArraySeq[ViewGroup]): DisplayCover = synchronized {
    var i = all.length - 1
    while (i >= 0 && !all(i).isOf(picture, groups)) i -= 1
    if (i < 0) drop(isAll = false)
    val taken = if (i < 0) new DisplayCover(picture, groups) else all.remove(i)
    all += taken
    taken
  }

  /** null if the last frame of this picture was not of these very eyes, or has left out nothing */
  def ofFrame(picture: HdrPicture, groups: ArraySeq[ViewGroup]): DisplayCover | Null = synchronized {
    all.find(_.isFrameOf(picture, groups)).orNull
  }

  override def close(): Unit = synchronized(drop(isAll = true))

  /** those of closed pictures, and the one used the longest ago if there are many */
  private def drop(isAll: Boolean): Unit = {
    var i = 0
    while (i < all.length) {
      if (isAll || all(i).isDone || all.length - i >= DisplayCovers.most) all.remove(i).close()
      else i += 1
    }
  }
}


private[scene] object DisplayCovers {
  /** panes of an editor; more of them than this lose what they know in turn */
  private inline val most = 16
}
