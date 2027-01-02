package me.kright.prostor.nature.plant

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.nature.plant.PlantAtlas.{columns, rise, rows, viewHeight, viewWidth}

import java.awt.image.BufferedImage
import java.util.stream.IntStream

/** Draws a plant from all around into its [[PlantAtlas]], on the processor: colours with the share of a texel that is covered, and normals as seen in the picture. */
private[nature] final class PlantViews(mesh: PlantMesh, painted: PlantPainter, crownFrom: Double) {
  private val inside = mesh.places.filter(_.y > -0.1)
  /** metres over the ground of what is in the middle of each picture */
  val middle: Double = 0.5 * inside.map(_.y).max
  /** metres from the middle to the edge of a picture */
  val halfWidth: Double = inside.map(place => Math.hypot(place.x, place.z)).max * PlantViews.margin
  val halfHeight: Double = inside.map(place => Math.hypot(place.y - middle, Math.hypot(place.x, place.z) * Math.sin(rows * rise))).max * PlantViews.margin

  // as they are before the views come into them
  private val colors = argb(painted.colors)
  private val normals = argb(painted.normals)

  IntStream.range(0, columns * rows).parallel().forEach(i => new PlantView(mesh, colors, normals, middle, halfWidth, halfHeight, turn = 2 * Math.PI * (i % columns) / columns, rise * (i / columns), crownFrom)
    .write(painted.colors, painted.normals, x = i % columns * viewWidth, y = i / columns * viewHeight))

  private def argb(image: BufferedImage): Array[Int] = image.getRGB(0, 0, image.getWidth, image.getHeight, null, 0, image.getWidth)
}


private[nature] object PlantViews {
  /** nothing reaches the edge of a picture, or the next one would have a part of it in smaller mips */
  private inline val margin = 1.06
}
