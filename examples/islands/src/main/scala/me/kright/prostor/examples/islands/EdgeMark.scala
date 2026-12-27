package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.text.TextAlign
import me.kright.prostor.view.Camera

/** Where at the edge of a display to tell of a thing that is not seen there, and the way to turn to it.
 *
 * @param x with `y`: shares of the display from its top left corner, as a line of text takes them */
final case class EdgeMark(arrow: String, x: Double, y: Double) derives CanEqual {
  def align: TextAlign = arrow match {
    case "←" => TextAlign.Left
    case "→" => TextAlign.Right
    case _ => TextAlign.Middle
  }
}


object EdgeMark {
  /** the lines of the game are above and below */
  private val (highest, lowest) = (0.14, 0.86)

  /** Above or below for what is so ahead, else on the side to which the turn is shorter, as high as the thing will be seen after it; on the right for what is straight behind. */
  def towards(point: Pga3dPoint, camera: Camera): EdgeMark = {
    val way = point - camera.eye
    val (right, up, ahead) = (way.antiDotI(camera.axisRight), way.antiDotI(camera.axisUp), way.antiDotI(camera.axisForward))
    camera.placeOf(point).filter(place => place.x >= 0 && place.x <= 1) match {
      case Some(place) => if (place.y < 0.5) EdgeMark("↑", place.x, highest) else EdgeMark("↓", place.x, lowest)
      case None =>
        val y = (camera.window.top - up / Math.max(Math.hypot(right, ahead), 1e-9)) / camera.window.height
        EdgeMark(if (right < 0) "←" else "→", if (right < 0) 0.02 else 0.98, Math.clamp(y, highest, lowest))
    }
  }
}
