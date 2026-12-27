package me.kright.prostor.scene.cull

import me.kright.gametools.flatarray.FlatView
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.ViewGroup

/** Blended objects from the farthest to the nearest. By the distance to the eye and not by the depth: so displays of one eye have one
 * order, and what crosses the seam between them is blended alike on both sides. */
final class BlendedOrder {
  /** the distance, turned over, in the high half and the number of the object in the low one */
  private var keys = new Array[Long](16)
  private var count = 0

  def size: Int = count

  /** the number of the object that is drawn as the `i`-th */
  def apply(i: Int): Int = {
    require(i < count, s"the object $i of $count blended ones")
    keys(i).toInt
  }

  /** of equally far ones the one of the lower number goes first */
  def sort(centers: FlatView[Pga3dPoint], eye: Pga3dPoint): Unit = {
    count = centers.size
    if (keys.length < count) keys = new Array[Long](Math.max(count, 2 * keys.length))
    for (i <- FastRange(count)) {
      // the bits of a float not below 0 grow with it
      val nearness = ~java.lang.Float.floatToRawIntBits((centers(i) - eye).norm.toFloat)
      keys(i) = nearness.toLong << 32 | i
    }
    java.util.Arrays.sort(keys, 0, count)
  }
}


object BlendedOrder {
  /** whose distances order what `group` shows: of two eyes the middle */
  def eyeOf(group: ViewGroup): Pga3dPoint = {
    val first = group.cameras(0).eye
    val toOthers = group.cameras.foldLeft(Pga3dVector.zero)((sum, camera) => sum + (camera.eye - first))
    first + toOthers / group.cameras.size
  }
}
