package me.kright.prostor.importer.leaves

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.importer.SortKey

/** What is seen of a cloud of leaves from afar, from directions all around: the near ones hide those behind them. */
final class LeafVisibility(cloud: LeafCloud) {
  /** m² of each leaf, on average over the directions */
  val ofLeaves: Array[Double] = new Array[Double](cloud.size)

  /** from each direction, the mean of what is seen; a leaf seen from its back is lit by the opposite normal if it shows both sides */
  private val normals: FlatArray[Pga3dVector] = {
    val result = FlatArray[Pga3dVector](2 * LeafView.axes.size)
    val picture = new LeafPicture
    LeafView.axes.foreachWithIndex { (axis, i) =>
      val view = LeafView(cloud, axis)
      val order = view.nearestFirst
      result(2 * i) = look(view, picture, axis, order, fromFront = true)
      result(2 * i + 1) = look(view, picture, axis, order, fromFront = false)
    }
    result
  }

  /**
   * By how much a matt surface under a sun is brighter or darker than the other, as a share of the mean over all suns: the root of the mean square
   * over directions of the eye and of the sun. Of light on a normal, max(0, n·s), it takes the first two terms, 1/4 + n·s/2.
   */
  def lightDifferenceTo(other: LeafVisibility): Double = {
    var sum = 0.0
    for (i <- FastRange(normals.size)) sum += (normals(i) - other.normals(i)).normSquare
    Math.sqrt(sum / normals.size * 4 / 3)
  }

  private def look(view: LeafView, picture: LeafPicture, axis: Pga3dVector, order: Array[Long], fromFront: Boolean): Pga3dVector = {
    view.reset(picture)
    var seen, x, y, z = 0.0
    for (i <- FastRange(order.length)) {
      val leaf = SortKey.number(order(if (fromFront) i else order.length - 1 - i))
      val area = view.cover(picture, leaf, fromFront)
      ofLeaves(leaf) += area / (2 * LeafView.axes.size)
      seen += area
      val isBack = cloud.facings(leaf).antiDotI(axis) > 0.0 != fromFront
      val lit = if (isBack) -area else area
      x += lit * cloud.normals(leaf).x
      y += lit * cloud.normals(leaf).y
      z += lit * cloud.normals(leaf).z
    }
    if (seen > 0.0) Pga3dVector(x / seen, y / seen, z / seen) else Pga3dVector(0, 0, 0)
  }
}
