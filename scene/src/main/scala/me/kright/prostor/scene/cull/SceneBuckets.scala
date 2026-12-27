package me.kright.prostor.scene.cull

import me.kright.prostor.scene.{DrawBucket, MaterialCoverage}
import me.kright.prostor.scene.gpu.ObjectBounds

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** The numbers of the buckets a scene has met, from 1 on, and how many objects are in each: as long is the list of it in every view. */
final class SceneBuckets {
  private val numbers = mutable.LinkedHashMap[DrawBucket, Int]()
  /** by number, as long at once as it may be: threads that draw read it while new ones come */
  private val known = new Array[DrawBucket | Null](ObjectBounds.bucket.largest + 1)
  private val reaches = new Array[Float](ObjectBounds.bucket.largest + 1)
  /** the numbers of the buckets of markings, from the lowest layer to the highest */
  @volatile private var markings = ArraySeq.empty[Int]
  private val counts = new Array[Int](ObjectBounds.bucket.largest + 1)
  private val batches = new Array[Long](ObjectBounds.bucket.largest + 1)

  /** the largest number given */
  def size: Int = numbers.size

  /** a new one gets the next number and keeps it
   *
   * @param reach of the type of its materials */
  def numberOf(bucket: DrawBucket, reach: Double): Int = numbers.getOrElseUpdate(bucket, {
    if (size == ObjectBounds.bucket.largest) {
      throw new IllegalStateException(s"no number for $bucket: a scene has ${ObjectBounds.bucket.largest} buckets at most, 8 for each type of materials and 4 for each layer of its markings")
    }
    known(size + 1) = bucket
    reaches(size + 1) = reach.toFloat
    if (bucket.coverage == MaterialCoverage.Marking) markings = (markings :+ (size + 1)).sortBy(apply(_).layer)
    size + 1
  })

  def apply(number: Int): DrawBucket = known(number).nn

  /** metres that the vertices of its objects move at most; 0 for the number 0, which holes have */
  def reachOf(number: Int): Float = reaches(number)

  /** the numbers of those that hold markings, from the lowest layer to the highest */
  def ofMarkings: ArraySeq[Int] = markings

  def objectCount(number: Int): Int = counts(number)

  /** of all its objects, by the versions that have the most */
  private[scene] def batchCount(number: Int): Long = batches(number)

  private[scene] def count(number: Int, added: Int): Unit = counts(number) += added

  private[scene] def countBatches(number: Int, added: Long): Unit = batches(number) += added
}
