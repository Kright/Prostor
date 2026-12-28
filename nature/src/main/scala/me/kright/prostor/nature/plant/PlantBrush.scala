package me.kright.prostor.nature.plant

import me.kright.prostor.model.LinearColor

import java.awt.geom.{Line2D, Path2D}
import java.awt.{BasicStroke, Color, Graphics2D}

/** Draws the same strokes into the colours and the normals of a plant. Its y goes up; what is drawn leans to the right and up by so much, 0 for what lies flat. */
private[nature] final class PlantBrush(val onColors: Graphics2D, val onNormals: Graphics2D) {
  def line(x: Double, y: Double, toX: Double, toY: Double, thick: Double, color: LinearColor, leanX: Double = 0, leanY: Double = 0): Unit = {
    val stroke = new BasicStroke(thick.toFloat, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
    onColors.setStroke(stroke)
    onNormals.setStroke(stroke)
    take(color, leanX, leanY)
    val shape = new Line2D.Double(x, y, toX, toY)
    onColors.draw(shape)
    onNormals.draw(shape)
  }

  def fill(shape: Path2D, color: LinearColor, leanX: Double, leanY: Double): Unit = {
    take(color, leanX, leanY)
    onColors.fill(shape)
    onNormals.fill(shape)
  }

  private def take(color: LinearColor, leanX: Double, leanY: Double): Unit = {
    onColors.setColor(new Color(PlantTexels.srgb(color)))
    onNormals.setColor(new Color(PlantTexels.lean(leanX, -leanY)))
  }
}
