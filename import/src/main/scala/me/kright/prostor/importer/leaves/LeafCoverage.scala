package me.kright.prostor.importer.leaves

import me.kright.gametools.mathutil.FastRange

/** How large a cloud of leaves looks from afar. */
final class LeafCoverage(cloud: LeafCloud) {
  /** m² of the picture from each direction; leaves seen from both sides cover as much from the back as from the front, whichever are nearer */
  val fromDirections: Array[Double] = {
    val sides = if (cloud.isTwoSided) Array(true) else Array(true, false)
    val picture = new LeafPicture
    LeafView.axes.toArray.flatMap { axis =>
      val view = LeafView(cloud, axis)
      sides.map(covered(view, picture, _))
    }
  }

  val mean: Double = fromDirections.sum / fromDirections.length

  private def covered(view: LeafView, picture: LeafPicture, fromFront: Boolean): Double = {
    view.reset(picture)
    var sum = 0.0
    for (leaf <- FastRange(cloud.size)) {
      sum += view.cover(picture, leaf, fromFront)
    }
    sum
  }

  /** the root of the mean square over the directions, as a share of the other */
  def differenceTo(other: LeafCoverage): Double = {
    var sum = 0.0
    for (i <- FastRange(fromDirections.length)) {
      val difference = fromDirections(i) - other.fromDirections(i)
      sum += difference * difference
    }
    Math.sqrt(sum / fromDirections.length) / other.mean
  }
}
