package me.kright.prostor.editor

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.light.{LampColor, PlacedLamp}
import me.kright.prostor.view.LineColor

/** A lamp has nothing to be seen, and by day not its light either: each that is a thing by itself has a disk in the colour of its light, as large from afar, and a chosen one the lines of its cone. */
private[editor] final class LampMarks(app: ProstorApp, scene: EditedScene, chosen: ChosenThings, states: ThingStates) {
  /** over the world, between `nextFrame` and `draw`
   *
   * @param hanging a new one at the mouse, whose cone is drawn too; null for none */
  def draw(hanging: String | Null): Unit = for (thing <- scene.standing.layout.things.valuesIterator if thing.lamp != null && !states.isHidden(thing.name)) {
    val name = thing.name
    val lamp = scene.standing.lamp(name).nn
    val pose = scene.standing.node(name).inWorld().pose
    val color = ChoiceColors.of(chosen, name)
    if (chosen.contains(name) || name.equals(hanging)) drawLight(lamp, thing.lamp.nn.inner, pose.origin, pose.axisX, pose.axisY, pose.axisZ, color)
    else if (thing.lamp.nn.outer != null) app.lines.add(pose.origin, pose.origin + pose.axisZ * LampMarks.ahead, color, width = 1.5)
    dot(pose.origin, LampMarks.rim, LineColor.black)
    dot(pose.origin, LampMarks.ring, color)
    dot(pose.origin, LampMarks.disk, LampMarks.colorOf(lamp.lamp.color))
  }

  private def drawLight(lamp: PlacedLamp, inner: Double, at: Pga3dPoint, right: Pga3dVector, up: Pga3dVector, ahead: Pga3dVector, color: LineColor): Unit = {
    val (outer, reach, length) = (lamp.lamp.beam.outer, lamp.lamp.reach, LampMarks.edgeOf(lamp))
    val faint = color.withOpacity(0.45)

    def ringOfCone(angle: Double, color: LineColor, width: Double): Unit =
      circle(at + ahead * (Math.cos(angle) * length), right, up, Math.sin(angle) * length, color, width)

    if (outer < Math.PI) {
      ringOfCone(outer, color, width = 2)
      if (inner > 0) ringOfCone(inner, faint, width = 1.5)
      for (side <- LampMarks.sides) {
        val way = ahead * Math.cos(outer) + (right * side.x + up * side.y) * Math.sin(outer)
        app.lines.add(at, at + way * length, color.withOpacity(0.8), width = 1.5)
      }
      app.lines.add(at, at + ahead * reach, faint, width = 1.5)
      dot(at + ahead * reach, LampMarks.end, color)
    } else {
      circle(at, right, up, reach, faint, width = 1.5)
      circle(at, up, ahead, reach, faint, width = 1.5)
      circle(at, ahead, right, reach, faint, width = 1.5)
    }
  }

  private def circle(middle: Pga3dPoint, right: Pga3dVector, up: Pga3dVector, radius: Double, color: LineColor, width: Double): Unit = {
    def corner(i: Int): Pga3dPoint = {
      val angle = 2 * Math.PI * i / LampMarks.corners
      middle + right * (radius * Math.cos(angle)) + up * (radius * Math.sin(angle))
    }

    for (i <- 0 until LampMarks.corners) app.lines.add(corner(i), corner(i + 1), color, width)
  }

  /** a line without a length is round */
  private def dot(at: Pga3dPoint, pixels: Double, color: LineColor): Unit = app.lines.add(at, at, color, pixels)
}


private[editor] object LampMarks {
  /** Metres of the edge of a cone as it is drawn: a new lamp hangs so high, and the panel tells the light that comes so far. */
  inline val edge = 3.0
  /** metres to where an unchosen one looks */
  private inline val ahead = 0.5
  /** pixels */
  private inline val rim = 15.0
  private inline val ring = 13.0
  private inline val disk = 8.0
  private inline val end = 6.0
  private inline val corners = 48
  private val sides = Array(Pga3dVector(1, 0, 0), Pga3dVector(0, 1, 0), Pga3dVector(-1, 0, 0), Pga3dVector(0, -1, 0))

  def edgeOf(lamp: PlacedLamp): Double = Math.min(edge, lamp.lamp.reach)

  /** as bright as a screen has it */
  def colorOf(light: LampColor): LineColor = {
    val most = Math.max(light.r, Math.max(light.g, light.b))
    LineColor(SrgbCurve.fromLinear(light.r / most), SrgbCurve.fromLinear(light.g / most), SrgbCurve.fromLinear(light.b / most))
  }
}
