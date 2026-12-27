package me.kright.prostor.engine

import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{HdrPicture, LineColor, Lines, Viewpoint}
import me.kright.prostor.light.ShadowFrustum
import me.kright.prostor.scene.SceneView
import me.kright.prostor.vulkan.VulkanCommandList

/** Lines over the scene of an app that show what the engine has decided for the frame; seen through things, fainter. All are off at first and cost nothing then; those that are on make objects
 * each frame. What they are drawn by a program can read: `app.shadows.lampFrusta` and the others. */
final class SceneMarks private[engine](app: ProstorApp) extends AutoCloseable {
  private var made: Lines | Null = null
  private val recount = new SceneRecount(app, period = 0.05)

  /** squares on the ground up to which each level of the sun's shadow is read, in the colours of [[SceneView.SunMaps]] */
  var sun = false
  /** metres from the eye down to that ground */
  var eyeHeight = 1.5
  /** where the map of each lamp looks, yellow, with its side in texels at the lamp; red: it shines through walls */
  var lamps = false
  /** metres from a lamp to where its lines end, if its map does not end before: whole ones of a street are a net over the picture */
  var lampMetres = 1.0
  /** precise boxes, cyan, with the side of the largest map of each; red: it has the common ones */
  var boxes = false
  /** Balls around what is not drawn, for it is behind other things: none while the setting `skipsCovered` is off. They are some frames old, and the loop goes through all objects for them. */
  var covered = false

  private[engine] def isAny: Boolean = sun || lamps || boxes || covered

  /** before the list of a frame, for it has one of its own */
  private[engine] def update(): Unit = if (covered && app.isSceneDrawn) recount.update(findsCovered = true)

  /** after all that is of the scene in the picture */
  private[engine] def draw(list: VulkanCommandList, viewpoint: Viewpoint, picture: HdrPicture): Unit = {
    val lines = this.lines
    lines.clear()
    val eye = viewpoint.position
    if (sun) for ((level, i) <- app.shadows.sunFrusta(eye).zipWithIndex) {
      val corners = level.at(eye.y - eyeHeight)
      for (k <- corners.indices) lines.add(corners(k), corners((k + 1) % corners.length), SceneView.SunMaps.colorOf(i))
    }
    if (lamps) app.shadows.lampFrusta.foreach { lamp =>
      val whole = lamp.corners.map(corner => (corner - lamp.place).norm).max
      show(lamp.scaled(Math.min(lampMetres / whole, 1)), LineColor.yellow, viewpoint)
    }
    if (boxes) app.shadows.boxFrusta.foreach(show(_, SceneMarks.cyan, viewpoint))
    if (covered) recount.covered.foreach(circle(_, eye))
    lines.draw(list, viewpoint, picture)
  }

  override def close(): Unit = {
    recount.close()
    val lines = made
    made = null
    if (lines != null) lines.close()
  }

  private def lines: Lines = {
    val known = made
    if (known != null) known
    else {
      val lines = new Lines(app.glsl, hidden = 0.3)(using app.device)
      made = lines
      lines
    }
  }

  private def show(frustum: ShadowFrustum, color: LineColor, viewpoint: Viewpoint): Unit = {
    val shown = if (frustum.side > 0) color else LineColor.red
    frustum.addTo(lines, shown)
    val at = app.onDisplay(viewpoint, frustum.place)
    if (at != null && at.isShown) app.text.line(frustum.side.toString, at.x, at.y, size = 0.02, shown, display = at.display)
  }

  /** as it is seen */
  private def circle(ball: Pga3dSphere, eye: Pga3dPoint): Unit = {
    val away = ball.center - eye
    if (away.norm > ball.r) {
      val up = if (Math.abs(away.y) < 0.9 * away.norm) Pga3dVector(0, 1, 0) else Pga3dVector(0, 0, 1)
      val right = Pga3dVector.crossRightHanded(up, away).normalizedByNorm
      val top = Pga3dVector.crossRightHanded(away, right).normalizedByNorm
      def around(i: Int): Pga3dPoint = {
        val angle = 2 * Math.PI * i / SceneMarks.sides
        ball.center + right * (ball.r * Math.cos(angle)) + top * (ball.r * Math.sin(angle))
      }
      for (i <- 0 until SceneMarks.sides) lines.add(around(i), around(i + 1), LineColor.white, width = 1)
    }
  }
}


private object SceneMarks {
  private val cyan = LineColor(0.1, 0.8, 0.9)
  /** of a circle */
  private inline val sides = 16
}
