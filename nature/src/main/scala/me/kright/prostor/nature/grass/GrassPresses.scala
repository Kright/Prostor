package me.kright.prostor.nature.grass

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint

/** Where grass lies in this frame: a few of the places that the program tells. */
private[nature] final class GrassPresses {
  import GrassPresses.*

  /** x, y, z, radius of each */
  private var told = new Array[Double](4 * most)
  private var count = 0
  /** the same of the chosen ones, for the card */
  val floats: Array[Float] = new Array[Float](4 * most)

  def add(places: FlatArray[Pga3dPoint], radius: Double): Unit = {
    require(radius > 0, s"grass is pressed in a circle of $radius m")
    if (4 * (count + places.size) > told.length) told = java.util.Arrays.copyOf(told, 8 * (count + places.size))
    var i = 0
    while (i < places.size) {
      val place = places(i)
      told(4 * count) = place.x
      told(4 * count + 1) = place.y
      told(4 * count + 2) = place.z
      told(4 * count + 3) = radius
      count += 1
      i += 1
    }
  }

  /** the nearest to the eye come first
   *
   * @return how many there are */
  def choose(eye: Pga3dPoint): Int = {
    val chosen = Math.min(count, most)
    var to = 0
    while (to < chosen) {
      var nearest = to
      var i = to + 1
      while (i < count) {
        if (farOf(i, eye) < farOf(nearest, eye)) nearest = i
        i += 1
      }
      swap(to, nearest)
      var k = 0
      while (k < 4) {
        floats(4 * to + k) = told(4 * to + k).toFloat
        k += 1
      }
      to += 1
    }
    chosen
  }

  def clear(): Unit = count = 0

  private def farOf(i: Int, eye: Pga3dPoint): Double = {
    val x = told(4 * i) - eye.x
    val y = told(4 * i + 1) - eye.y
    val z = told(4 * i + 2) - eye.z
    x * x + y * y + z * z
  }

  private def swap(i: Int, j: Int): Unit = {
    var k = 0
    while (k < 4) {
      val kept = told(4 * i + k)
      told(4 * i + k) = told(4 * j + k)
      told(4 * j + k) = kept
      k += 1
    }
  }
}


private[nature] object GrassPresses {
  inline val most = 8
}
