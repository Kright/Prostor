package me.kright.prostor.remote

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.scene.SceneNode

import scala.collection.immutable.ArraySeq

/** What any program can be asked. */
private[remote] object EngineTools {
  def of(app: ProstorApp): ArraySeq[RemoteTool] =
    ArraySeq(PictureTool(app), PixelTool(app), PickTool(app), NodesTool(app), ExplainTool(app), CountsTool(app), FrameTool(app), ImageTool(app), SettingsTool(app))

  /** a tool is of a scene that is drawn */
  def requireScene(app: ProstorApp): Unit = {
    if (!app.isSceneDrawn) {
      val loaded = app.loading.name
      throw new IllegalStateException(
        if (loaded != null) s"The program has not drawn its scene yet: it is still making \"$loaded\", ${app.loading.done} of ${app.loading.total}. Ask again in some seconds"
        else "The program has drawn no scene in the picture of now: it draws by passes of its own, which `frame` and `image` tell of, or its window has just got another size: ask again")
    }
  }

  /** what is unknown is refused with the paths there are */
  def nodeOf(app: ProstorApp, path: String): SceneNode = {
    requireScene(app)
    app.scene.node(path)
  }

  /** x and y of `width` × `height` pixels */
  def requirePixel(app: ProstorApp, x: Int, y: Int): Unit = {
    if (x >= app.width || y >= app.height) {
      throw new IllegalArgumentException(s"The pixel $x, $y is outside: the windows show ${app.width} x ${app.height} pixels, counted from 0 at the top left corner")
    }
  }
}
