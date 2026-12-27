package me.kright.prostor.remote

import me.kright.prostor.engine.{ProstorApp, ShownPixels}
import me.kright.prostor.view.DisplayArea
import me.kright.prostor.scene.SceneView

import scala.collection.immutable.ArraySeq

/** what a window shows, or a part of it */
private final class WindowPicture(app: ProstorApp, window: Int, asked: Option[DisplayArea]) extends RemoteAnswering {
  if (window >= app.windows.length) throw new IllegalArgumentException(s"picture: there is no window $window, there are ${app.windows.length} and they count from 0")
  private val images = app.shownImages(window)
  private val shown = images.shown(window).info
  private val part = asked.getOrElse(DisplayArea(0, 0, shown.width, shown.height))
  if (part.x + part.width > shown.width || part.y + part.height > shown.height) {
    throw new IllegalArgumentException(s"picture: `part` goes beyond the window of ${shown.width} x ${shown.height} pixels")
  }
  private val pixels: ShownPixels = app.shownPixels(window)
  private val view: SceneView | Null = app.view
  private val (scale, left, top) = {
    val area = images.areas(window)
    (images.scale, area.x - images.margin, area.y - images.margin)
  }

  override def poll(): RemoteAnswer | Null = {
    val bytes = pixels.ready
    if (bytes == null) null
    else {
      val step = Math.ceilDiv(Math.max(part.width, part.height), WindowPicture.mostSide)
      val name = if (app.windows.length == 1) "The window" else s"The window $window of ${app.windows.length}"
      val old = if (app.isDrawing) "" else ". **It is minimized or covered and is not drawn now: this is the last that it has shown**"
      val instead = if (view == null) "" else s"\nIt shows the view $view in place of light, which the program or its user has switched on: ${ScenePicture.legendOf(view)}"
      val picture = RemotePicture.of(bytes, shown.width, part.x, part.y, part.width, part.height)
      val text = s"$name, ${shown.width} x ${shown.height} pixels${if (asked.isEmpty) "" else s", of it ${part.width} x ${part.height} from ${part.x}, ${part.y}"}$old. " +
          s"For `pixel` and `pick`: x = ${left + Math.round(part.x * scale)} + ${NodeText.number(step * scale)} · x here, y = ${top + Math.round(part.y * scale)} + ${NodeText.number(step * scale)} · y here.$instead"
      RemoteAnswer.beside(new RemoteContent(text, ArraySeq(picture.smaller(step))))
    }
  }

  override def close(): Unit = pixels.close()
}


private object WindowPicture {
  /** what an agent sees without its being made smaller on the way */
  inline val mostSide = 2000
}
