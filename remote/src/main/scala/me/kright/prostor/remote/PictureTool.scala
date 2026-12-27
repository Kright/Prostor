package me.kright.prostor.remote

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.view.{DisplayArea, Displays, Viewpoint}
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.SceneView

import scala.collection.immutable.ArraySeq

/** What a window shows, or the scene from any place and in any view. */
private[remote] object PictureTool {
  private val view = RemoteParameter.choice("view", "numbers in place of light, each explained with its picture. A thing that flickers: Layers. Wrong light on a surface: Normals. Coarse shadows: SunMaps. " +
    "Lamps: Lamps. A blurred surface: Texels. A form that jumps: Versions. A slow frame: Overdraw, Triangles", ArraySeq.from(SceneView.values).map(_.toString))
  private val node = RemoteParameter.text("node", "the path of a node to look at, so that the whole of it is in the picture")
  private val from = RemoteParameter.point("from", "where the eye is, in the world, metres, y up; without it that of the window, or for a `node` as far from it as it needs")
  private val to = RemoteParameter.point("to", "what the eye looks at; without it where the window looks")
  private val fov = RemoteParameter.number("fov", "the angle from the top of the picture to its bottom, radians: 1 is usual, 0.1 a long lens", 0.01, 2.6)
  private val stops = RemoteParameter.number("stops", "brighter than the window by so many stops, 3 is eight times: to see into what is black; below 0 for what is burnt out", -20, 20)
  private val width = RemoteParameter.whole("width", "pixels, 1280 without it", 16, 2048)
  private val height = RemoteParameter.whole("height", "pixels, 720 without it", 16, 2048)
  private val part = RemoteParameter.area("part", "of the picture of the window, by pixels of it, to see them one by one")
  private val window = RemoteParameter.whole("window", "which one, 0 is the first", 0, 63)
  private val ofScene = ArraySeq(view, node, from, to, fov, stops, width, height)
  private val ofWindow = ArraySeq(part, window)

  def apply(app: ProstorApp): RemoteTool = RemoteTool("picture",
    "A picture. **With nothing told: what the window shows now**, panels, text and glare too; look at it first. With any of view, node, from, to, fov, stops: the scene drawn once more beside the " +
      "window, which shows nothing of it, by its own light and shadows: from another place, behind a wall, darker or brighter, or as numbers of its pixels. That picture has no passes of the program's own, " +
      "no text, no panels, no glare. Its first `view` takes some seconds.",
    ofScene ++ ofWindow) { asked =>
    val told = ofScene.filter(asked.get(_).nonEmpty)
    if (told.isEmpty) new WindowPicture(app, asked.get(window).getOrElse(0), asked.get(part))
    else {
      for (parameter <- ofWindow if asked.get(parameter).nonEmpty) {
        throw new IllegalArgumentException(s"picture: `${parameter.name}` is of the window's own picture, and with `${told.head.name}` another one is drawn: `fov` makes that one nearer")
      }
      EngineTools.requireScene(app)
      val shown = asked.get(view).map(SceneView.valueOf).orNull
      if (shown != null) {
        val why = app.scene.views.refusal(shown)
        if (why != null) throw new IllegalStateException(s"There is no view $shown here: $why")
      }
      new ScenePicture(app, eyesOf(app, asked), shown, asked.get(stops).getOrElse(0.0))
    }
  }

  private def eyesOf(app: ProstorApp, asked: RemoteArguments): PictureEyes = {
    val shown = app.shownEyes
    if (ArraySeq(node, from, to, fov, width, height).forall(asked.get(_).isEmpty)) return PictureEyes.ofWindows(shown, app.width, app.height)

    val (wide, high) = (asked.get(width).getOrElse(1280), asked.get(height).getOrElse(720))
    val aspect = wide.toDouble / high
    val middle = shown.groups(shown.groups.length / 2).cameras(0)
    val ball = asked.get(node).map { path =>
      if (asked.get(to).nonEmpty) throw new IllegalArgumentException("picture: `node` and `to` both say what to look at")
      val found = EngineTools.nodeOf(app, path)
      val ball = app.scene.ballOf(found)
      if (ball == null) throw new IllegalArgumentException(s"$found has nothing to draw at it or below it") else ball
    }

    val (eye, target, angle) = ball match {
      case Some(ball) =>
        val (center, radius) = (ball.center, Math.max(ball.r, 1e-3))
        val away = shown.position - center
        asked.get(from) match {
          case Some(eye) =>
            // as much as shows the whole of it
            val half = Math.asin(Math.min(radius / Math.max((eye - center).norm, 1e-9), 0.9))
            (eye, center, asked.get(fov).getOrElse(2 * Math.atan(Math.tan(half) / Math.min(aspect, 1))))
          case None =>
            val angle = asked.get(fov).getOrElse(0.8)
            val half = Math.atan(Math.tan(angle / 2) * Math.min(aspect, 1))
            val way = if (away.norm > 1e-3) away / away.norm else -middle.axisForward
            (center + way * (radius / Math.sin(half)), center, angle)
        }
      case None =>
        val eye = asked.get(from).getOrElse(shown.position)
        (eye, asked.get(to).getOrElse(eye + middle.axisForward), asked.get(fov).getOrElse(1.0))
    }
    val distance = (target - eye).norm
    if (distance < 1e-6) throw new IllegalArgumentException("picture: the eye is at the very place it looks at")
    val displays = Displays.single(angle, aspect).copy(near = Math.min(0.1, distance * 0.01))
    val viewpoint = displays.viewpoint(Placement.looking(eye, target).pose, ArraySeq(DisplayArea(0, 0, wide, high)))
    new PictureEyes(viewpoint, wide, high, step = 0, s"${wide} x $high pixels from ${NodeText.of(eye)} towards ${NodeText.of(target)}, ${NodeText.number(angle)} radians high")
  }
}


/** @param step how many pixels of the windows one of the picture is, across and down; 0 for another place
 *  @param text where it is seen from */
private final class PictureEyes(val viewpoint: Viewpoint, val width: Int, val height: Int, val step: Int, val text: String)


private object PictureEyes {
  /** with four samples a pixel some 60 bytes each */
  private inline val mostPixels = 1 << 22

  def ofWindows(eyes: Viewpoint, width: Int, height: Int): PictureEyes = {
    var step = 1
    while ((width / step).toLong * (height / step) > mostPixels) step += 1
    val groups = eyes.groups.map(group => group.copy(x = group.x / step, y = group.y / step, width = Math.max(group.width / step, 1), height = Math.max(group.height / step, 1)))
    new PictureEyes(eyes.copy(groups = groups), width / step, height / step, step, s"${width / step} x ${height / step} pixels from the eye of the window, at ${NodeText.of(eyes.position)}")
  }
}
