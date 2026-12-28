package me.kright.prostor.nature.plant

import me.kright.gametools.mathutil.MathUtil.smoothStep
import me.kright.prostor.model.LinearColor
import me.kright.prostor.nature.plant.PlantAtlas.{cell, height, width}
import me.kright.prostor.nature.plant.PlantTexels.{lean, mean, srgb, tinted}
import me.kright.prostor.nature.{Noise, PlantHabit, PlantKind}

import java.awt.geom.{AffineTransform, Path2D}
import java.awt.image.BufferedImage
import java.awt.{Graphics2D, RenderingHints}
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Draws the twigs and the bark of a plant into its [[PlantAtlas]]. Each leaf has a tilt of its own, so a flat twig is not lit as one. */
private[nature] final class PlantPainter(kind: PlantKind) {
  import PlantPainter.*

  val colors: BufferedImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
  /** x to the right and y up in red and green, 0.5 for 0 */
  val normals: BufferedImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
  private val random = new Random(kind.name.hashCode)
  /** texels of a metre on a twig */
  private val scale = cell / kind.twig
  private val wood = if (kind.isWhite) LinearColor(0.075, 0.052, 0.040) else kind.barkColor

  fill(normals, lean(0, 0))
  for (picture <- 0 until 2) kind.habit match {
    case PlantHabit.Spruce => at(picture, leaves)(paintFan())
    case PlantHabit.Pine => at(picture, leaves)(paintTuft())
    case _ => at(picture, leaves)(paintSpray())
  }
  at(1, bark)(paintBare())
  paintBark()
  spreadColors()

  /** of the two pictures of twigs */
  val outlines: ArraySeq[PlantOutline] =
    ArraySeq(0, 1).map(picture => if (kind.habit == PlantHabit.Bare) PlantOutline.of(colors, 1, bark) else PlantOutline.of(colors, picture, leaves))

  /** a square with its root above and its tip below; `paint` has them the other way round */
  private def at(column: Int, row: Int)(paint: PlantBrush => Unit): Unit = {
    def on(image: BufferedImage): Graphics2D = {
      val graphics = image.createGraphics().nn
      graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
      graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
      graphics.setClip(column * cell + 4, row * cell + 4, cell - 8, cell - 8)
      graphics.translate(column * cell, (row + 1) * cell)
      graphics.scale(1, -1)
      graphics
    }

    val brush = new PlantBrush(on(colors), on(normals))
    paint(brush)
    brush.onColors.dispose()
    brush.onNormals.dispose()
  }

  /** a twig that divides twice, a leaf at each knot; from its root at the bottom to its tip */
  private def paintSpray()(brush: PlantBrush): Unit = {
    val long = kind.leaf * scale

    def branch(x: Double, y: Double, turn: Double, length: Double, depth: Int): Unit = {
      val steps = Math.max((length / (0.62 * long)).round.toInt, 3)
      var (atX, atY, angle) = (x, y, turn)
      for (i <- 1 to steps) {
        val (toX, toY) = (atX + Math.sin(angle) * length / steps, atY - Math.cos(angle) * length / steps)
        brush.line(atX, atY, toX, toY, thick = Math.max((4.5 - 1.6 * depth) * (1 - 0.6 * i / steps), 1.1), mean(wood, kind.leafColor, 0.25 * depth))
        atX = toX
        atY = toY
        angle += random.between(-0.17, 0.17)
        val isEnough = if (depth == 0) i > 1 && i < steps && i % 2 == 0 else i % 2 == 0 && i < steps
        if (depth < 2 && isEnough) for (side <- Array(-1, 1) if random.nextDouble() < 0.86)
          branch(atX, atY, angle + side * random.between(0.55, 1.0), length * (if (depth == 0) 0.62 else 0.40) * (1.2 - 0.75 * i / steps) * random.between(0.75, 1.1), depth + 1)
        if (depth > 0 || 2 * i > steps) for (side <- Array(-1, 1) if random.nextDouble() < 0.58) leaf(atX, atY, angle + side * random.between(0.5, 1.3))
      }
      leaf(atX, atY, angle)
    }

    def leaf(x: Double, y: Double, turn: Double): Unit = {
      val length = long * random.between(0.7, 1.2)
      // seen aslant, so not all are as wide
      val half = 0.62 * length * kind.leafWidth * random.between(0.5, 1.0)
      val color = tinted(kind.leafColor, light = random.between(0.65, 1.3), yellow = random.between(-0.15, 0.3))
      val (leanX, leanY) = (0.45 * random.nextGaussian(), 0.45 * random.nextGaussian())
      for (side <- Array(-1.0, 1.0)) {
        val outline = new Path2D.Double
        outline.moveTo(0, 0)
        outline.curveTo(side * half * 1.1, -0.15 * length, side * half * 1.05, -0.65 * length, 0, -length)
        outline.closePath()
        outline.transform(placed(x, y, turn))
        // the halves of a leaf are folded along its middle
        brush.fill(outline, tinted(color, light = 1 + 0.10 * side, yellow = 0), leanX + side * 0.3 * Math.cos(turn), leanY - side * 0.3 * Math.sin(turn))
      }
    }

    branch(cell / 2.0, cell - 5, 0, cell * 0.68, 0)
  }

  /** a flat bough of a spruce: twigs aside, twigs on those, needles all along */
  private def paintFan()(brush: PlantBrush): Unit = {
    val middle = cell / 2.0

    def needled(x: Double, y: Double, toX: Double, toY: Double, light: Double): Unit = {
      val length = Math.hypot(toX - x, toY - y)
      val (alongX, alongY) = ((toX - x) / length, (toY - y) / length)
      brush.line(x, y, toX, toY, thick = 2.4, wood)
      val count = (length / 2.2).toInt
      for (i <- 0 until count; side <- Array(-1, 1)) {
        val t = i.toDouble / count
        val needle = kind.leaf * scale * (1 - 0.4 * t) * random.between(0.7, 1.1)
        val ahead = random.between(0.5, 1.1)
        val (wayX, wayY) = (alongX * ahead - side * alongY, alongY * ahead + side * alongX)
        val norm = needle / Math.hypot(wayX, wayY)
        val (fromX, fromY) = (x + alongX * length * t, y + alongY * length * t)
        // the young ones at the tip are lighter
        brush.line(fromX, fromY, fromX + wayX * norm, fromY + wayY * norm, thick = 2.0, tinted(kind.leafColor, light * random.between(0.55, 1.25) * (0.8 + 0.6 * t * t), yellow = 0.25 * t * t),
          leanX = 0.35 * wayX + 0.25 * random.nextGaussian(), leanY = -0.35 * wayY + 0.25 * random.nextGaussian())
      }
    }

    val pairs = 9
    for (i <- 0 until pairs; side <- Array(-1, 1)) {
      val along = (i + random.between(-0.3, 0.3)) / pairs
      val y = cell - 14 - (cell - 90) * along
      val length = cell * 0.47 * Math.pow(1 - along, 0.75) * Math.min(0.55 + 2.5 * along, 1) * random.between(0.72, 1.05) + 16
      val turn = random.between(0.85, 1.1)
      val (toX, toY) = (middle + side * length * Math.sin(turn), y - length * Math.cos(turn))
      val light = random.between(0.8, 1.15)
      for (j <- 1 to 3 if length > 60; up <- Array(-1, 1) if random.nextDouble() < 0.7) {
        val t = 0.25 * j + random.between(-0.05, 0.05)
        val (fromX, fromY) = (middle + (toX - middle) * t, y + (toY - y) * t)
        val sub = length * 0.30 * (1.2 - t)
        val angle = Math.atan2(toY - y, toX - middle) + up * random.between(0.55, 0.85)
        needled(fromX, fromY, fromX + sub * Math.cos(angle), fromY + sub * Math.sin(angle), light * 0.9)
      }
      needled(middle, y, toX, toY, light)
    }
    needled(middle, cell - 6, middle, 24, 1)
  }

  /** long needles in brushes at the ends of a twig */
  private def paintTuft()(brush: PlantBrush): Unit = {
    val long = kind.leaf * scale

    def tuft(x: Double, y: Double, turn: Double): Unit = {
      for (i <- 0 until 90) {
        val back = random.nextDouble()
        val (fromX, fromY) = (x - Math.sin(turn) * back * long * 1.9, y + Math.cos(turn) * back * long * 1.9)
        val angle = turn + random.between(-1.5, 1.5) * (0.6 + 0.4 * back)
        val length = long * random.between(0.55, 1.35)
        val (wayX, wayY) = (Math.sin(angle), -Math.cos(angle))
        brush.line(fromX, fromY, fromX + wayX * length, fromY + wayY * length, thick = 2.1, tinted(kind.leafColor, (0.5 + 0.9 * i / 90) * random.between(0.75, 1.2), yellow = random.between(-0.1, 0.2)),
          leanX = 0.5 * wayX + 0.2 * random.nextGaussian(), leanY = -0.5 * wayY + 0.2 * random.nextGaussian())
      }
    }

    val middle = cell / 2.0
    val ends = Array.tabulate(9) { i =>
      val turn = (if (i % 2 == 0) 1 else -1) * (0.25 + 0.11 * i) + random.between(-0.12, 0.12)
      val length = cell * random.between(0.42, 0.62) * (1.12 - 0.05 * i)
      (middle + Math.sin(turn) * length, cell * 0.86 - Math.cos(turn) * length, turn)
    } :+ (middle, cell * 0.2, 0.0)
    brush.line(middle, cell - 5, middle, cell * 0.2, thick = 5, wood)
    for ((x, y, _) <- ends) brush.line(middle, cell * 0.86, x, y, thick = 3, wood)
    for ((x, y, turn) <- ends) tuft(x, y, turn)
  }

  private def paintBare()(brush: PlantBrush): Unit = {
    def branch(x: Double, y: Double, turn: Double, length: Double, thick: Double): Unit = {
      val bend = random.between(-0.18, 0.18)
      val (midX, midY) = (x + Math.sin(turn) * length / 2, y - Math.cos(turn) * length / 2)
      val (toX, toY) = (midX + Math.sin(turn + bend) * length / 2, midY - Math.cos(turn + bend) * length / 2)
      val color = tinted(wood, random.between(0.8, 1.1), yellow = 0)
      brush.line(x, y, midX, midY, thick, color)
      brush.line(midX, midY, toX, toY, thick * 0.8, color)
      if (thick > 1.5) for (i <- 0 until 4) {
        val t = 0.3 + 0.22 * i
        branch(x + (toX - x) * t, y + (toY - y) * t, turn + (if (i % 2 == 0) 1 else -1) * random.between(0.35, 0.85), length * random.between(0.42, 0.62), thick * 0.62)
      }
    }

    branch(cell / 2.0, cell - 5, 0, cell * 0.55, thick = 8)
  }

  private def paintBark(): Unit = {
    def noise(x: Int, y: Int, cellsX: Int, cellsY: Int, shift: Double): Double =
      0.5 + 0.5 * Noise.value(Math.floorMod(x, cell).toDouble * cellsX / cell, y.toDouble * cellsY / cell + shift * 40, period = cellsX)

    /** plates between cracks */
    def heightAt(x: Int, y: Int): Double =
      if (kind.isWhite) 0.5 + 0.1 * noise(x, y, 40, 60, 0.3)
      else {
        // cracks go up and down, and none of them closes a loop: they fade before
        val bent = x + (22 * (noise(x, y, 8, 9, 0.2) - 0.5)).toInt
        val crack = smoothStep(0.0, 0.45, Math.abs(noise(bent, y, 26, 5, 0.1) - 0.5) * 2 + 0.55 * smoothStep(0.45, 0.8, noise(x, y, 11, 9, 0.7)))
        val fine = smoothStep(0.0, 0.5, Math.abs(noise(bent, y, 52, 13, 0.4) - 0.5) * 2)
        0.6 * crack + 0.2 * fine + 0.2 * noise(x, y, 80, 30, 0.5)
      }

    val relief = if (kind.isWhite) 1.5 else 5.0
    for (y <- 0 until cell; x <- 0 until cell) {
      val height = heightAt(x, y)
      val color = if (kind.isWhite) {
        val lips = smoothStep(0.62, 0.72, noise(x, y, 5, 40, 0.9) * 0.75 + 0.35 * noise(x, y, 16, 70, 0.4)) * smoothStep(0.35, 0.55, noise(x, y, 7, 18, 0.6))
        mean(tinted(kind.barkColor, light = 0.8 + 0.35 * noise(x, y, 8, 6, 0.8), yellow = 0.1 * noise(x, y, 5, 5, 0.2)), LinearColor(0.02, 0.018, 0.016), 0.93 * lips)
      } else tinted(kind.barkColor, light = 0.35 + 0.95 * height + 0.35 * (noise(x, y, 30, 12, 0.35) - 0.5), yellow = 0.12 * (noise(x, y, 6, 5, 0.6) - 0.5))
      colors.setRGB(x, bark * cell + y, 0xff000000 | srgb(color))
      normals.setRGB(x, bark * cell + y, 0xff000000 | lean(relief * (heightAt(x - 1, y) - heightAt(x + 1, y)), relief * (heightAt(x, y + 1) - heightAt(x, y - 1))))
    }
  }

  /** what is not covered has the mean colour of leaves, or edges would be dark */
  private def spreadColors(): Unit = for ((column, row) <- Array((0, leaves), (1, leaves), (1, bark))) {
    val under = srgb(if (row == leaves) kind.leafColor else wood)
    for (y <- row * cell until (row + 1) * cell; x <- column * cell until (column + 1) * cell if colors.getRGB(x, y) >>> 24 == 0) colors.setRGB(x, y, under)
  }

  private def fill(image: BufferedImage, color: Int): Unit =
    for (y <- 0 until height; x <- 0 until width) image.setRGB(x, y, 0xff000000 | color)

  private def placed(x: Double, y: Double, turn: Double): AffineTransform = {
    val place = AffineTransform.getTranslateInstance(x, y).nn
    place.rotate(turn)
    place
  }
}


private[nature] object PlantPainter {
  // rows of cells
  private inline val bark = 2
  private inline val leaves = 3
}
