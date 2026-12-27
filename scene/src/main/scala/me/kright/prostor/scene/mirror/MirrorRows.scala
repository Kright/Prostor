package me.kright.prostor.scene.mirror

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.view.{HdrPicture, ViewGroup}
import me.kright.prostor.scene.{MirrorView, SceneMirrors}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Where the pictures of mirrors lie: in rows from the top left corner, the highest first. */
private[scene] final class MirrorRows {
  private val xs = new Array[Int](SceneMirrors.most)
  private val ys = new Array[Int](SceneMirrors.most)
  /** of all rows together */
  var width = 0
  var height = 0

  /** @param views by their height, falling; if there is no room, all are made smaller alike */
  def pack(views: ArrayBuffer[MirrorView], picture: HdrPicture): ArraySeq[ViewGroup] = {
    var shrink = 1.0
    place(views, shrink, picture.width)
    while (width > picture.width || height > picture.height) {
      shrink *= 0.9
      place(views, shrink, picture.width)
    }
    val groups = new Array[ViewGroup](views.length)
    for (i <- FastRange(groups.length)) {
      val view = views(i)
      groups(i) = ViewGroup(view.camera, xs(i) + MirrorRows.margin, ys(i) + MirrorRows.margin, sizeOf(view.width, shrink), sizeOf(view.height, shrink))
        .widened(MirrorRows.margin, MirrorRows.margin, MirrorRows.margin, MirrorRows.margin)
    }
    ArraySeq.unsafeWrapArray(groups)
  }

  private def place(views: ArrayBuffer[MirrorView], shrink: Double, room: Int): Unit = {
    var pixels = 0.0
    var widest = 0
    for (i <- FastRange(views.length)) {
      pixels += roomOf(views(i).width, shrink).toDouble * roomOf(views(i).height, shrink)
      widest = Math.max(widest, roomOf(views(i).width, shrink))
    }
    // about three to two
    val rowWidth = Math.min(room, Math.max(widest, Math.sqrt(pixels * 1.5).toInt))

    width = 0
    height = 0
    var x = 0
    var y = 0
    for (i <- FastRange(views.length)) {
      val across = roomOf(views(i).width, shrink)
      if (x > 0 && x + across > rowWidth) {
        x = 0
        y = height
      }
      xs(i) = x
      ys(i) = y
      x += across
      width = Math.max(width, x)
      height = Math.max(height, y + roomOf(views(i).height, shrink))
    }
  }

  private def sizeOf(pixels: Int, shrink: Double): Int = Math.max((pixels * shrink).toInt, 1)

  private def roomOf(pixels: Int, shrink: Double): Int = sizeOf(pixels, shrink) + 2 * MirrorRows.margin
}


private object MirrorRows {
  /** pixels around what the glass shows, for the filter */
  inline val margin = 2
}
