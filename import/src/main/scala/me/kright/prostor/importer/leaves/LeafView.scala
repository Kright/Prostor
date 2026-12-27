package me.kright.prostor.importer.leaves

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.importer.SortKey

/** A cloud of leaves from afar, along one axis: from its front, where it points to, or from its back. */
final class LeafView(cloud: LeafCloud, axis: Pga3dVector) {
  private val right = Pga3dVector.crossRightHanded(if (Math.abs(axis.y) < 0.9) Pga3dVector.y else Pga3dVector.x, axis).normalizedByNorm
  private val up = Pga3dVector.crossRightHanded(axis, right)
  private var minX, minY = Double.PositiveInfinity
  private var maxX, maxY = Double.NegativeInfinity

  /** metres; found by a method, for the JIT leaves a long loop of a constructor in the interpreter */
  private val pixel: Double = measure()

  /** for a look from the front or from the back */
  def reset(picture: LeafPicture): Unit =
    if (pixel > 0.0) picture.reset(Math.ceil((maxX - minX) / pixel).toInt + 1, Math.ceil((maxY - minY) / pixel).toInt + 1) else picture.reset(1, 1)

  /** @return m² of the picture that the leaf takes of what is still clear, none if it shows its back that is not drawn */
  def cover(picture: LeafPicture, leaf: Int, fromFront: Boolean): Double =
    if (pixel > 0.0 && (cloud.isTwoSided || cloud.facings(leaf).antiDotI(axis) > 0.0 == fromFront)) {
      val t = cloud.triangles(leaf)
      pixel * pixel * picture.cover(cloud.opacity, x(t.a), y(t.a), x(t.b), y(t.b), x(t.c), y(t.c))
    } else {
      0.0
    }

  /** by the middles, from the front; see [[SortKey]] */
  def nearestFirst: Array[Long] = {
    val keys = new Array[Long](cloud.size)
    for (leaf <- FastRange(cloud.size)) {
      keys(leaf) = SortKey.of(-cloud.centers(leaf).toVectorUnsafe.antiDotI(axis), leaf)
    }
    java.util.Arrays.sort(keys)
    keys
  }

  private def x(corner: Pga3dPoint): Double = (corner.toVectorUnsafe.antiDotI(right) - minX) / pixel

  private def y(corner: Pga3dPoint): Double = (corner.toVectorUnsafe.antiDotI(up) - minY) / pixel

  private def measure(): Double = {
    var area = 0.0
    for (leaf <- FastRange(cloud.size)) {
      area += cloud.areas(leaf) * Math.abs(cloud.facings(leaf).antiDotI(axis))
      val triangle = cloud.triangles(leaf)
      widen(triangle.a)
      widen(triangle.b)
      widen(triangle.c)
    }
    Math.max(Math.sqrt(area / cloud.size) / LeafView.pixelsInLeaf, Math.max(maxX - minX, maxY - minY) / LeafView.largestPicture)
  }

  private def widen(corner: Pga3dPoint): Unit = {
    val x = corner.toVectorUnsafe.antiDotI(right)
    val y = corner.toVectorUnsafe.antiDotI(up)
    minX = Math.min(minX, x)
    minY = Math.min(minY, y)
    maxX = Math.max(maxX, x)
    maxY = Math.max(maxY, y)
  }
}

object LeafView {
  private inline val pixelsInLeaf = 3
  private inline val largestPicture = 1000

  /** evenly over half a sphere, by the golden angle */
  val axes: FlatArray[Pga3dVector] = FlatArray.from(Iterator.tabulate(12) { i =>
    val y = (i + 0.5) / 12
    val around = i * Math.PI * (3 - Math.sqrt(5))
    val aside = Math.sqrt(1 - y * y)
    Pga3dVector(aside * StrictMath.cos(around), y, aside * StrictMath.sin(around))
  })
}
