package me.kright.prostor.bench

import java.util.Locale

/** Where two images of one shape differ.
 *
 * @param errors of each pixel, the greatest of its channels: of what is shown a share of the whole range, of light a share of the brighter of the
 *               two. Above 0 wherever a bit differs, of alpha too */
final class ImageDifference(val width: Int, val height: Int, val errors: Array[Float]) {
  val count: Int = errors.count(_ > 0)
  /** of the pixel that differs most, the first of them */
  val worst: Int = errors.indices.maxBy(errors(_))
  /** left, top, right, bottom, the last two are outside */
  val box: (Int, Int, Int, Int) = {
    val differing = errors.indices.filter(errors(_) > 0)
    if (differing.isEmpty) (0, 0, 0, 0)
    else (differing.map(_ % width).min, differing.head / width, differing.map(_ % width).max + 1, differing.last / width + 1)
  }

  def isNone: Boolean = count == 0

  def countOver(error: Double): Int = errors.count(_ > error)
}


object ImageDifference {
  /** in place of an error that is less, or not a number */
  private inline val least = 1e-9f

  def ofShown(a: BenchImage, b: BenchImage): ImageDifference = of(a, b)((x, y) => Math.abs(x - y))

  /** @param floor of light: what is darker is compared as if it were as bright as this */
  def ofLight(a: BenchImage, b: BenchImage, floor: Float): ImageDifference =
    of(a, b)((x, y) => Math.abs(x - y) / Math.max(floor, Math.max(Math.abs(x), Math.abs(y))))

  private inline def of(a: BenchImage, b: BenchImage)(inline error: (Float, Float) => Float): ImageDifference = {
    require(a.width == b.width && a.height == b.height && a.format == b.format, s"${a.shape} and ${b.shape}")
    val errors = new Array[Float](a.width * a.height)
    var pixel = 0
    while (pixel < errors.length) {
      if (!a.isSame(b, pixel)) {
        var most = least
        var channel = 0
        while (channel < 3) {
          val (x, y) = (a(pixel, channel), b(pixel, channel))
          val differs = if (x.isFinite && y.isFinite) error(x, y) else if (x.isNaN && y.isNaN || x == y) 0f else 1f
          most = Math.max(most, differs)
          channel += 1
        }
        errors(pixel) = most
      }
      pixel += 1
    }
    new ImageDifference(a.width, a.height, errors)
  }
}
