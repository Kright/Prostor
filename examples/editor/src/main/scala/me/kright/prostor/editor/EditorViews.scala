package me.kright.prostor.editor

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.scene.SceneView

import scala.collection.immutable.ArraySeq

/** How the picture is drawn, the menu of Z: lit, or one of the views of the engine. */
private[editor] final class EditorViews(app: ProstorApp, tell: String => Unit) {
  def choices: ArraySeq[MenuChoice] = MenuChoice("lit", isNow = app.view == null)(app.view = null) +: SceneView.values.to(ArraySeq).map { view =>
    MenuChoice(s"$view: ${view.title}", isNow = app.view == view)(choose(view))
  }

  private def choose(view: SceneView): Unit = {
    val why = app.scene.views.refusal(view)
    if (why == null) app.view = view else tell(s"$view: not here, $why")
  }
}
