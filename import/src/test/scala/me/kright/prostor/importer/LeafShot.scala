package me.kright.prostor.importer

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.Mesh

import java.util.stream.IntStream

/**
 * A picture of one version of a mesh from afar, eight samples along each side of a pixel, matt leaves before a bright sky.
 *
 * @param isThere what of a leaf is not cut out, by its uv
 */
final class LeafShot(mesh: Mesh, lod: Int, towardsEye: Pga3dVector, metresPerPixel: Double, isTwoSided: Boolean, isThere: (Double, Double) => Boolean) {
  private val samples = 8
  private val step = metresPerPixel / samples
  private val right = Pga3dVector.crossRightHanded(Pga3dVector(0.1, 1, 0.2), towardsEye).normalizedByNorm
  private val up = Pga3dVector.crossRightHanded(towardsEye, right)
  // the same for all versions
  private val half = Math.ceil(1.6 * mesh.box.halfSize.norm / metresPerPixel).toInt + 1

  val width: Int = 2 * half
  private val row = width * samples
  private val nearest = Array.fill(row * row)(Double.NegativeInfinity)
  private val light = new Array[Double](row * row)

  private val lod0 = mesh.lods(lod)
  for (corner <- lod0.firstIndex until lod0.firstIndex + lod0.indexCount by 3) draw(corner)

  private def covered: Iterator[Int] = nearest.indices.iterator.filter(nearest(_) > Double.NegativeInfinity)

  /** m² */
  val coverage: Double = covered.size * step * step

  /** of what is covered */
  val meanLight: Double = covered.map(light(_)).sum / covered.size

  val pixels: Array[Double] = {
    val sums = new Array[Double](width * width)
    for (y <- 0 until row; x <- 0 until row) {
      val sample = y * row + x
      sums(y / samples * width + x / samples) += (if (nearest(sample) > Double.NegativeInfinity) 0.4 * light(sample) else 1.0)
    }
    sums.map(_ / (samples * samples))
  }

  /** the share of the covered pixels which differ by more than 0.16 from all of those round the same place in the other picture, or the other's from ours */
  def missed(other: LeafShot): Double =
    0.5 * (missedIn(other) + other.missedIn(this)) * metresPerPixel * metresPerPixel / other.coverage

  private def missedIn(other: LeafShot): Int =
    (for (y <- 1 until width - 1; x <- 1 until width - 1) yield {
      val around = for (dy <- -1 to 1; dx <- -1 to 1) yield other.pixels((y + dy) * width + x + dx)
      val here = pixels(y * width + x)
      here < around.min - 0.16 || here > around.max + 0.16
    }).count(identity)

  private def draw(corner: Int): Unit = {
    val vertices = Array.tabulate(3)(i => mesh.indices(corner + i))
    val points = vertices.map(mesh.positions(_) - mesh.box.center)
    val xs = points.map(p => p.antiDotI(right) / step + row / 2)
    val ys = points.map(p => p.antiDotI(up) / step + row / 2)
    val depths = points.map(_.antiDotI(towardsEye))
    val area = (xs(1) - xs(0)) * (ys(2) - ys(0)) - (xs(2) - xs(0)) * (ys(1) - ys(0))
    if (area > 0 || (isTwoSided && area < 0)) {
      val shine = vertices.map(vertex => 0.3 + 0.7 * Math.max(0, Math.signum(area) * mesh.surface.normal(vertex).antiDotI(LeafShot.sun)))
      for (y <- Math.ceil(ys.min - 0.5).toInt to Math.floor(ys.max - 0.5).toInt; x <- Math.ceil(xs.min - 0.5).toInt to Math.floor(xs.max - 0.5).toInt) {
        val b = ((x + 0.5 - xs(0)) * (ys(2) - ys(0)) - (xs(2) - xs(0)) * (y + 0.5 - ys(0))) / area
        val c = ((xs(1) - xs(0)) * (y + 0.5 - ys(0)) - (x + 0.5 - xs(0)) * (ys(1) - ys(0))) / area
        val shares = Array(1 - b - c, b, c)

        def mixed(of: Array[Double]): Double = shares(0) * of(0) + shares(1) * of(1) + shares(2) * of(2)

        if (shares.min >= 0 && mixed(depths) > nearest(y * row + x) &&
          isThere(mixed(vertices.map(mesh.surface.u(_))), mixed(vertices.map(mesh.surface.v(_))))) {
          nearest(y * row + x) = mixed(depths)
          light(y * row + x) = mixed(shine)
        }
      }
    }
  }
}

object LeafShot {
  private val sun = Pga3dVector(-0.45, 0.62, -0.35).normalizedByNorm

  /** from the sides and from above, as leaves are seen */
  val views: Vector[Pga3dVector] = Vector.tabulate(8) { i =>
    val height = Vector(0.1, 0.5, 0.2, 0.8)(i % 4)
    Pga3dVector(Math.cos(2.4 * i), height, Math.sin(2.4 * i)).normalizedByNorm
  }

  /** the first version and another from each of the views, on all threads */
  def pairs(mesh: Mesh, lod: Int, views: Vector[Pga3dVector], isTwoSided: Boolean, isThere: (Double, Double) => Boolean): Vector[(LeafShot, LeafShot)] = {
    val shots = Array.ofDim[LeafShot](views.size, 2)
    IntStream.range(0, 2 * views.size).parallel().forEach { i =>
      shots(i / 2)(i % 2) = LeafShot(mesh, if (i % 2 == 0) 0 else lod, views(i / 2), metresPerPixel = mesh.lods(lod).error, isTwoSided, isThere)
    }
    shots.toVector.map(pair => (pair(0), pair(1)))
  }
}
