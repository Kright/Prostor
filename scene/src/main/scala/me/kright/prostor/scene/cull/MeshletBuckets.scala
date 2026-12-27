package me.kright.prostor.scene.cull

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.scene.gpu.ObjectBounds
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.GpuAddress

/** Which buckets go by pieces in a selection, and how many batches of them there is room for in each. */
private[scene] final class MeshletBuckets {
  private val rooms = new Array[Int](ObjectBounds.bucket.largest + 1)
  /** by the number of a bucket, and one more */
  private val firsts = new Array[Int](ObjectBounds.bucket.largest + 2)
  private var count = 0

  /** of all; 0: everything is drawn whole */
  def room: Int = firsts(count + 1)

  def roomOf(bucket: Int): Int = rooms(bucket)

  def first(bucket: Int): Int = firsts(bucket)

  /** A bucket that wants no more than an even share of what is left gets all of it, the others share the rest. What it wants is known by the finest versions of all that stands,
   * so while everything finds room a frame never asks which.
   *
   * @param most batches of all buckets */
  def share(buckets: SceneBuckets, most: Int): Unit = {
    count = buckets.size
    var left = most
    var open = 0
    FastRange.cfor(1, _ < count + 1, _ + 1) { bucket =>
      rooms(bucket) = if (wantOf(buckets, bucket) > 0) MeshletBuckets.undecided else 0
      if (rooms(bucket) != 0) open += 1
    }
    var isChanged = true
    while (open > 0 && isChanged) {
      isChanged = false
      val even = left / open
      FastRange.cfor(1, _ < count + 1, _ + 1) { bucket =>
        if (rooms(bucket) == MeshletBuckets.undecided && wantOf(buckets, bucket) <= even) {
          rooms(bucket) = wantOf(buckets, bucket).toInt
          left -= rooms(bucket)
          open -= 1
          isChanged = true
        }
      }
    }
    FastRange.cfor(1, _ < count + 1, _ + 1) { bucket =>
      if (rooms(bucket) == MeshletBuckets.undecided) rooms(bucket) = left / open
      firsts(bucket + 1) = firsts(bucket) + rooms(bucket)
    }
  }

  /** by the number of a bucket, for shaders */
  def write(list: VulkanCommandList, buckets: SceneBuckets): GpuAddress[MeshletBucket] = list.write(count + 1) { bucket =>
    MeshletBucket(firsts(bucket), if (bucket == 0) 0 else rooms(bucket), hasCone = if (bucket == 0 || buckets(bucket).doubleSided) 0 else 1)
  }

  private def wantOf(buckets: SceneBuckets, bucket: Int): Long =
    if (buckets(bucket).coverage.isSolid && buckets.reachOf(bucket) == 0) buckets.batchCount(bucket) else 0
}


private[scene] object MeshletBuckets {
  private inline val undecided = -1
}
