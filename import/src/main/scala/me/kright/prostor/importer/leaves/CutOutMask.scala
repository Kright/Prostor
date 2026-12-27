package me.kright.prostor.importer.leaves

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.importer.Pixels
import me.kright.prostor.model.{Texture, Uv, UvTransform, Wrap}

import java.util.BitSet

/** Which texels of an image a cut-out keeps, a bit for each. */
final class CutOutMask(texels: Pixels, threshold: Double) {
  val width: Int = texels.width
  val height: Int = texels.height
  private val isThere = BitSet(width * height)
  mark()

  private def mark(): Unit = {
    val row = new Array[Int](width)
    for (y <- FastRange(height)) {
      texels.readRow(y, row)
      for (x <- FastRange(width)) {
        if (Pixels.alpha(row(x)) >= threshold * 255) isThere.set(y * width + x)
      }
    }
  }

  /** the share of the surface that is there, by some points of enough of the triangles */
  def shareOf(shown: ShownTriangles, texture: Texture, uv: UvTransform): Double = {
    val step = Math.max(1, shown.triangles.size / CutOutMask.enoughTriangles)
    var there, whole = 0.0
    for (triangle <- Iterator.range(0, shown.triangles.size, step); (b, c) <- CutOutMask.placesInTriangle) {
      val point = shown.point(triangle, b, c)
      val at = uv(Uv(point.u, point.v))
      whole += point.area
      if (holds(texel(at.u, width, texture.wrapU), texel(at.v, height, texture.wrapV))) there += point.area
    }
    if (whole > 0.0) there / whole else 1.0
  }

  def holds(x: Int, y: Int): Boolean = isThere.get(y * width + x)

  private def texel(u: Double, size: Int, wrap: Wrap): Int = {
    val place = wrap match {
      case Wrap.Repeat => u - Math.floor(u)
      case Wrap.Mirror => 1 - Math.abs(u - 2 * Math.floor(u / 2) - 1)
      case Wrap.Clamp => u
    }
    Math.clamp((place * size).toLong, 0, size - 1)
  }
}

object CutOutMask {
  given CanEqual[CutOutMask | Null, Null] = CanEqual.derived

  private inline val enoughTriangles = 2000

  /** shares of the second and the third corner, evenly over a triangle */
  private val placesInTriangle: Array[(Double, Double)] =
    for (i <- Array.range(0, 8); j <- Array.range(0, 8 - i)) yield ((i + 1.0 / 3) / 8, (j + 1.0 / 3) / 8)
}
