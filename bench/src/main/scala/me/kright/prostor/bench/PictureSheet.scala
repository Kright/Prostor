package me.kright.prostor.bench

import java.awt.image.BufferedImage
import java.awt.{Color, Font, Graphics2D, RenderingHints}
import java.nio.file.{Files, Path}
import javax.imageio.ImageIO

/** A png to see a difference by: before, after, where they differ, and the place of the greatest difference from near. A single pixel is seen in it,
 * however large the pictures are. */
final class PictureSheet(title: String, difference: PictureDifference) {
  import PictureSheet.*

  private val (before, after) = (asPng(difference.before.shown), asPng(difference.after.shown))
  private val errors: ImageDifference | Null = {
    val shown = difference.shown
    if (shown != null && !shown.isNone) shown else difference.light
  }
  /** three displays lie one under another, or nothing would be left of them */
  private val isWide = after.getWidth > 2 * after.getHeight
  private val columnWidth = if (isWide) width else (width - 2 * gap) / 3
  private val columnHeight = Math.max(before.getHeight.toDouble / before.getWidth, after.getHeight.toDouble / after.getWidth) * columnWidth
  private val stepX = if (isWide) 0 else columnWidth + gap
  private val stepY = if (isWide) columnHeight.toInt + caption else 0

  def write(file: Path): Unit = {
    val nearY = caption + 2 * stepY + columnHeight.toInt + caption
    val sheet = new BufferedImage(width, caption + nearY + nearSide, BufferedImage.TYPE_INT_RGB)
    val graphics = sheet.createGraphics
    graphics.setColor(new Color(40, 40, 44))
    graphics.fillRect(0, 0, sheet.getWidth, sheet.getHeight)
    graphics.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14))
    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
    say(graphics, title, 0, 0)

    val names = Seq("before", "after", "where they differ")
    val pictures = Seq(before, after, map(columnWidth, columnHeight.toInt))
    for (case ((name, picture: BufferedImage), i) <- names.zip(pictures).zipWithIndex) {
      val (x, y) = (i * stepX, caption + i * stepY)
      graphics.drawImage(picture, x, y + caption, columnWidth, (columnWidth.toDouble * picture.getHeight / picture.getWidth).toInt, null)
      say(graphics, name, x, y)
    }

    val differing = errors
    if (differing != null) {
      val left = Math.clamp(differing.worst % differing.width - nearPixels / 2, 0, Math.max(0, differing.width - nearPixels))
      val top = Math.clamp(differing.worst / differing.width - nearPixels / 2, 0, Math.max(0, differing.height - nearPixels))
      graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
      for (case (picture: BufferedImage, i) <- Seq(before, after, map(differing.width, differing.height)).zipWithIndex) {
        val x = i * (nearSide + gap)
        say(graphics, s"${names(i)}, from $left, $top", x, nearY)
        // light has the pixels of the picture, a window may have others
        val scale = picture.getWidth.toDouble / differing.width
        graphics.drawImage(picture, x, nearY + caption, x + nearSide, nearY + caption + nearSide,
          (left * scale).toInt, (top * scale).toInt, ((left + nearPixels) * scale).toInt, ((top + nearPixels) * scale).toInt, null)
      }
    }
    graphics.dispose()
    Files.createDirectories(file.toAbsolutePath.getParent)
    ImageIO.write(sheet, "png", file.toFile)
  }

  /** The greatest error under each pixel of it, on black: a difference that is there is never dark. */
  private def map(width: Int, height: Int): BufferedImage | Null = {
    val differing = errors
    if (differing == null) return null
    val most = new Array[Float](width * height)
    for (pixel <- differing.errors.indices if differing.errors(pixel) > 0) {
      val x = (pixel % differing.width).toLong * width / differing.width
      val y = (pixel / differing.width).toLong * height / differing.height
      val at = (y * width + x).toInt
      most(at) = Math.max(most(at), differing.errors(pixel))
    }
    val image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    for (at <- most.indices if most(at) > 0) image.setRGB(at % width, at / width, colorOf(most(at)))
    image
  }

  private def say(graphics: Graphics2D, text: String, x: Int, y: Int): Unit = {
    graphics.setColor(Color.WHITE)
    graphics.drawString(text, x + 4, y + 16)
  }
}


object PictureSheet {
  /** one picture as it is */
  def write(image: BenchImage, file: Path): Unit = {
    Files.createDirectories(file.toAbsolutePath.getParent)
    ImageIO.write(asPng(image), "png", file.toFile)
  }

  private inline val width = 1500
  private inline val gap = 6
  private inline val caption = 22
  /** a square of so many pixels is shown so large */
  private inline val nearPixels = 48
  private inline val nearSide = 480

  /** blue for a difference nobody sees, red for a step of 8 bits, yellow for the whole range */
  private def colorOf(error: Float): Int = {
    val stops = Math.clamp((Math.log10(error) + 2.4) / 2.4, -1.0, 1.0)
    if (stops < 0) new Color(60, 120, 255).getRGB else new Color(255, 40 + (215 * stops).toInt, 0).getRGB
  }

  /** as it is, though 10 bits for HDR look pale so */
  private def asPng(image: BenchImage): BufferedImage = {
    val png = new BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_RGB)

    def byte(pixel: Int, channel: Int): Int = Math.clamp(Math.round(255 * image(pixel, channel)), 0, 255)

    val row = new Array[Int](image.width)
    for (y <- 0 until image.height) {
      for (x <- 0 until image.width) {
        val pixel = y * image.width + x
        row(x) = byte(pixel, 0) << 16 | byte(pixel, 1) << 8 | byte(pixel, 2)
      }
      png.setRGB(0, y, image.width, 1, row, 0, image.width)
    }
    png
  }
}
