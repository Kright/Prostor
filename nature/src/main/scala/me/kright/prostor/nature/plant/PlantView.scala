package me.kright.prostor.nature.plant

import me.kright.gametools.mathutil.{MathUtil, SrgbCurve}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.nature.plant.PlantAtlas.{viewHeight, viewWidth}

import java.awt.image.BufferedImage

/** One picture of a [[PlantMesh]], from far away.
 *
 * @param colors    of the [[PlantAtlas]], 0xAARRGGBB
 * @param turn      of the eye about the plant, radians from z to x
 * @param rise      of the eye over the ground, radians
 * @param crownFrom metres over the ground: in its shade a trunk is darker */
private[nature] final class PlantView(mesh: PlantMesh, colors: Array[Int], normals: Array[Int], middle: Double, halfWidth: Double, halfHeight: Double, turn: Double, rise: Double, crownFrom: Double) {
  import PlantView.*

  private val toEye = Pga3dVector(Math.sin(turn) * Math.cos(rise), Math.sin(rise), Math.cos(turn) * Math.cos(rise))
  private val right = Pga3dVector(Math.cos(turn), 0, -Math.sin(turn))
  private val up = Pga3dVector.crossRightHanded(toEye, right)

  // by samples
  private val depths = Array.fill(width * height)(Double.NegativeInfinity)
  private val shown = new Array[Float](8 * width * height)

  for (i <- 0 until mesh.triangles.size by 3) draw(mesh.triangles(i), mesh.triangles(i + 1), mesh.triangles(i + 2))

  private def draw(i: Int, j: Int, k: Int): Unit = {
    val (a, b, c) = (mesh.places(i), mesh.places(j), mesh.places(k))
    val (ax, ay, bx, by, cx, cy) = (column(a), row(a), column(b), row(b), column(c), row(c))
    val area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax)
    if (Math.abs(area) < 1e-9) return
    val (depthA, depthB, depthC) = (depth(a), depth(b), depth(c))
    val (uvA, uvB, uvC) = (mesh.uvs(i), mesh.uvs(j), mesh.uvs(k))
    val (colorA, colorB, colorC) = (mesh.colors(i), mesh.colors(j), mesh.colors(k))
    val isBark = uvA.v < PlantAtlas.leavesFrom && uvA.u < 0.5
    // to the right and up in the picture of the triangle, for its normals
    val slope = (uvB.u - uvA.u) * (uvC.v - uvA.v) - (uvC.u - uvA.u) * (uvB.v - uvA.v)
    val rightwards = ((b - a) * (uvC.v - uvA.v) - (c - a) * (uvB.v - uvA.v)) / slope
    val upwards = ((b - a) * (uvC.u - uvA.u) - (c - a) * (uvB.u - uvA.u)) / slope

    var y = Math.max(Math.min(ay, Math.min(by, cy)).floor.toInt, 0)
    val lastY = Math.min(Math.max(ay, Math.max(by, cy)).ceil.toInt, height - 1)
    val firstX = Math.max(Math.min(ax, Math.min(bx, cx)).floor.toInt, 0)
    val lastX = Math.min(Math.max(ax, Math.max(bx, cx)).ceil.toInt, width - 1)
    while (y <= lastY) {
      var x = firstX
      while (x <= lastX) {
        val (px, py) = (x + 0.5, y + 0.5)
        val v = ((px - ax) * (cy - ay) - (py - ay) * (cx - ax)) / area
        val w = ((bx - ax) * (py - ay) - (by - ay) * (px - ax)) / area
        val u = 1 - v - w
        if (u >= 0 && v >= 0 && w >= 0) {
          val far = depthA * u + depthB * v + depthC * w
          val at = y * width + x
          if (far > depths(at)) {
            val texel = PlantAtlas.width * Math.min(((uvA.v * u + uvB.v * v + uvC.v * w) * PlantAtlas.height).toInt, PlantAtlas.height - 1) +
              Math.min(((uvA.u * u + uvB.u * v + uvC.u * w) * PlantAtlas.width).toInt, PlantAtlas.width - 1)
            val color = colors(texel)
            if (color >>> 24 > 127) {
              depths(at) = far
              val mapped = normals(texel)
              val (leanX, leanY) = ((mapped >> 16 & 0xff) / 127.5 - 1, (mapped >> 8 & 0xff) / 127.5 - 1)
              var normal = (mesh.normals(i) * u + mesh.normals(j) * v + mesh.normals(k) * w).normalizedByNorm
              if ((normal antiDotI toEye) < 0) normal = normal - toEye * (2 * (normal antiDotI toEye))
              val seen = (rightwards.normalizedByNorm * leanX + upwards.normalizedByNorm * leanY + normal * Math.sqrt(Math.max(1 - leanX * leanX - leanY * leanY, 0))).normalizedByNorm
              val green = colorA.g * u + colorB.g * v + colorC.g * w
              val shade = if (isBark) 0.85 - 0.3 * MathUtil.smoothStep(crownFrom - 0.5, crownFrom + 0.5, a.y * u + b.y * v + c.y * w) else 0.5 + 0.5 * Math.min(green, 1)
              put(at, color, shade * (colorA.r * u + colorB.r * v + colorC.r * w), shade * green, shade * (colorA.b * u + colorB.b * v + colorC.b * w), seen)
            }
          }
        }
        x += 1
      }
      y += 1
    }
  }

  private def put(at: Int, color: Int, r: Double, g: Double, b: Double, normal: Pga3dVector): Unit = {
    val to = 8 * at
    shown(to) = (linear(color >> 16 & 0xff) * r).toFloat
    shown(to + 1) = (linear(color >> 8 & 0xff) * g).toFloat
    shown(to + 2) = (linear(color & 0xff) * b).toFloat
    shown(to + 3) = (normal antiDotI right).toFloat
    shown(to + 4) = (normal antiDotI up).toFloat
    shown(to + 5) = Math.max(normal antiDotI toEye, 0).toFloat
  }

  private def column(place: Pga3dPoint): Double = ((place.x * right.x + place.z * right.z) / halfWidth * 0.5 + 0.5) * width

  private def row(place: Pga3dPoint): Double = (0.5 - (place.x * up.x + (place.y - middle) * up.y + place.z * up.z) / halfHeight * 0.5) * height

  private def depth(place: Pga3dPoint): Double = place.x * toEye.x + (place.y - middle) * toEye.y + place.z * toEye.z

  def write(toColors: BufferedImage, toNormals: BufferedImage, x: Int, y: Int): Unit = {
    val open = openness()
    val sums = new Array[Double](7)

    def add(at: Int): Unit = if (depths(at) > Double.NegativeInfinity) {
      for (c <- 0 until 3) sums(c) += shown(8 * at + c) * open(at)
      for (c <- 3 until 6) sums(c) += shown(8 * at + c)
      sums(6) += 1
    }

    def rgb: Int = PlantTexels.srgb(sums(0) / sums(6), sums(1) / sums(6), sums(2) / sums(6))

    def normal: Int = {
      val norm = Math.max(Math.sqrt(sums(3) * sums(3) + sums(4) * sums(4) + sums(5) * sums(5)), 1e-9)
      PlantTexels.normal(sums(3) / norm, sums(4) / norm)
    }

    // the mean goes under what is not covered, for smaller mips
    for (at <- depths.indices) add(at)
    val (meanColor, meanNormal) = (rgb, normal)
    for (texelY <- 0 until viewHeight; texelX <- 0 until viewWidth) {
      java.util.Arrays.fill(sums, 0)
      for (dy <- 0 until fine; dx <- 0 until fine) add((texelY * fine + dy) * width + texelX * fine + dx)
      val isCovered = sums(6) > 0
      toColors.setRGB(x + texelX, y + texelY, (255 * sums(6) / (fine * fine)).round.toInt << 24 | (if (isCovered) rgb else meanColor))
      toNormals.setRGB(x + texelX, y + texelY, 0xff000000 | (if (isCovered) normal else meanNormal))
    }
  }

  /** What stands behind its neighbours is darker: near the eye maps of shadows do that, this picture has none on itself. */
  private def openness(): Array[Float] = {
    val before = blurred(depths.map(depth => if (depth > Double.NegativeInfinity) depth else 0), depths.map(depth => if (depth > Double.NegativeInfinity) 1.0 else 0.0))
    Array.tabulate(depths.length)(at => if (depths(at) > Double.NegativeInfinity) (1 - 0.6 * MathUtil.smoothStep(0.0, 0.32 * halfWidth, before(at) - depths(at))).toFloat else 0f)
  }

  /** the mean of what is there in a square around each sample */
  private def blurred(values: Array[Double], weights: Array[Double]): Array[Double] = {
    val (sums, counts) = (summed(values), summed(weights))
    val radius = 9 * fine / 2
    Array.tabulate(values.length) { at =>
      val (x, y) = (at % width, at / width)
      val (x0, x1, y0, y1) = (Math.max(x - radius, 0), Math.min(x + radius + 1, width), Math.max(y - radius, 0), Math.min(y + radius + 1, height))
      def within(table: Array[Double]): Double = table(y1 * (width + 1) + x1) - table(y0 * (width + 1) + x1) - table(y1 * (width + 1) + x0) + table(y0 * (width + 1) + x0)
      within(sums) / Math.max(within(counts), 1)
    }
  }

  private def summed(values: Array[Double]): Array[Double] = {
    val table = new Array[Double]((width + 1) * (height + 1))
    for (y <- 0 until height; x <- 0 until width)
      table((y + 1) * (width + 1) + x + 1) = values(y * width + x) + table(y * (width + 1) + x + 1) + table((y + 1) * (width + 1) + x) - table(y * (width + 1) + x)
    table
  }
}


private[nature] object PlantView {
  /** samples along the side of a texel */
  private inline val fine = 3
  private inline val width = viewWidth * fine
  private inline val height = viewHeight * fine
  private val linears = Array.tabulate(256)(code => SrgbCurve.toLinear(code / 255.0))

  private def linear(code: Int): Double = linears(code)
}
