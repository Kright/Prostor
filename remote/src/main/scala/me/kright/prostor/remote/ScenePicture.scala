package me.kright.prostor.remote

import me.kright.prostor.engine.{ProstorApp, SceneShot}
import me.kright.prostor.scene.SceneView

import scala.collection.immutable.ArraySeq

/** the scene once more, beside the frames */
private final class ScenePicture(app: ProstorApp, eyes: PictureEyes, view: SceneView | Null, stops: Double) extends RemoteAnswering {
  private var shot: SceneShot | Null = null
  /** as the picture of the window; a size that was asked for stays */
  private val side = if (eyes.step == 0) 1 else Math.ceilDiv(Math.max(eyes.width, eyes.height), WindowPicture.mostSide)

  override def poll(): RemoteAnswer | Null = {
    val begun = shot
    if (begun == null) {
      if (view == null || app.prepareViews()) shot = new SceneShot(app, eyes.viewpoint, eyes.width, eyes.height, app.exposure * Math.pow(2, stops), view)
      null
    } else {
      val bytes = begun.ready
      if (bytes == null) null
      else {
        val picture = RemotePicture.of(bytes, eyes.width, 0, 0, eyes.width, eyes.height)
        RemoteAnswer.beside(new RemoteContent(text, ArraySeq(picture.smaller(side))))
      }
    }
  }

  override def close(): Unit = {
    val begun = shot
    shot = null
    if (begun != null) begun.close()
  }

  private def text: String = {
    val light = if (view == null) s"; white is ${NodeText.number(Math.pow(2, -stops) / app.exposure)} cd/m2" else s".\n${ScenePicture.legendOf(view)}"
    val pixels = if (eyes.step == 0) "" else s"\nFor `pixel` and `pick`: x = ${eyes.step * side} · x here, y = ${eyes.step * side} · y here."
    s"The scene, ${eyes.text}$light$pixels"
  }
}


private object ScenePicture {
  /** the colours as they are in the bytes */
  def legendOf(view: SceneView): String = {
    val stops = view.stops.map { stop =>
      val color = ArraySeq(stop.red, stop.green, stop.blue).map(share => "%02x".format(Math.round(255 * share)))
      s"${stop.text} is #${color.mkString}"
    }
    s"$view: ${view.title}${if (stops.isEmpty) "" else s": ${stops.mkString(", ")}, between two of them the colours between"}. Black: not of the scene, the sky or a pass of the program."
  }
}
