package me.kright.prostor.engine

import me.kright.prostor.scene.SeenDisplay
import me.kright.prostor.tone.CanvasImages
import me.kright.prostor.view.{ViewGroup, Viewpoint}

import scala.collection.immutable.ArraySeq

/** What is drawn into the picture of a canvas, as a player would name it: displays from left to right, and what the frames between them hide. */
private[engine] object CanvasDisplays {
  /** @param viewpoint as it is drawn, with what is beyond the displays
   *  @param shown     the same by `DisplayCanvas.withoutBorder` */
  def of(images: CanvasImages, viewpoint: Viewpoint, shown: Viewpoint): ArraySeq[SeenDisplay] = viewpoint.groups.zipWithIndex.map { (group, i) =>
    if (i >= shown.groups.length) SeenDisplay(nameOfStrip(images, group), group = null)
    else {
      val whole = shown.groups(i)
      SeenDisplay(s"display ${i + 1}", whole.copy(x = whole.x - images.margin, y = whole.y - images.margin))
    }
  }

  /** a wide frame has two */
  private def nameOfStrip(images: CanvasImages, group: ViewGroup): String = {
    val number = images.stripAreas.indexWhere(_.x == group.x)
    val before = images.strips.take(number)
    val beside = images.strips(number).beside
    val display = before.map(_.beside).distinct.count(_ != beside) + 1
    if (before.exists(_.beside == beside)) s"behind the frame left of display ${display + 1}" else s"behind the frame right of display $display"
  }
}
