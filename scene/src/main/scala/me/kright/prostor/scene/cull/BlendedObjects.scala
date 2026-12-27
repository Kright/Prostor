package me.kright.prostor.scene.cull

import me.kright.gametools.flatarray.FlatBuffer
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.scene.given
import me.kright.prostor.scene.gpu.{ObjectBounds, ObjectTable}

/** The blended objects of a scene as a selection has found them. Those of hidden nodes are not among them. */
private[scene] final class BlendedObjects {
  /** of the spheres */
  val centers: FlatBuffer[Pga3dPoint] = FlatBuffer[Pga3dPoint]()
  private var slots = new Array[Int](16)
  private var buckets = new Array[Int](16)

  def size: Int = centers.size

  def slotOf(i: Int): Int = slots(i)

  def bucketOf(i: Int): Int = buckets(i)

  def gather(from: ObjectTable): Unit = {
    centers.clear()
    for (k <- FastRange(from.blended.placeCount)) {
      val part = from.blended(k)
      if (part != null && part.chain != ObjectBounds.none.chain) {
        FastRange.cfor(part.firstSlot, _ < part.firstSlot + part.node.objectCount, _ + 1)(slot => add(slot, part.bucket, from.sphere(slot).center))
      }
    }
  }

  private def add(slot: Int, bucket: Int, center: Pga3dPoint): Unit = {
    if (size == slots.length) {
      slots = java.util.Arrays.copyOf(slots, 2 * size)
      buckets = java.util.Arrays.copyOf(buckets, 2 * size)
    }
    slots(size) = slot
    buckets(size) = bucket
    centers += center
  }
}
