package me.kright.prostor.bench.world

import me.kright.prostor.bench.given
import me.kright.prostor.vulkan.{VulkanFrame, VulkanRecord}

import scala.collection.mutable

/** What is known of each frame of a run, by its number from 0; written without allocation, for a pause of the collector would be the bench's own.
 *
 * @param room for frames */
final class FrameTrace(val room: Int) {
  var count = 0
  /** by `System.nanoTime` */
  val begunNs, doneNs = new Array[Long](room)
  /** of the thread of the loop: `nextFrame` without its wait for the GPU, the streamer, `draw` */
  val nextNs, followNs, drawNs, awaitNs = new Array[Long](room)
  val gpuNs = new Array[Long](room)
  /** in pauses of the garbage collector */
  val collectorMs = new Array[Int](room)
  /** tiles near the eye that are not there */
  val missing = new Array[Int](room)
  /** by the label of a pass with none inside, of the GPU */
  val passes: mutable.LinkedHashMap[String, Array[Long]] = mutable.LinkedHashMap()

  def cpuNs(frame: Int): Long = nextNs(frame) - awaitNs(frame) + followNs(frame) + drawNs(frame)

  /** the GPU is done with it */
  def add(frame: Int, of: VulkanFrame): Unit = {
    gpuNs(frame) = of.gpuNs
    awaitNs(frame) = of.awaitNs
    val record = of.record
    var row = 0
    while (row < record.rowCount) {
      val isLeaf = row + 1 == record.rowCount || record.parentOf(row + 1) != row
      if (isLeaf && record.gpuNsOf(row) != VulkanRecord.unknown) {
        val label = record.labelOf(row)
        var times = passes.getOrElse(label, null)
        if (times == null) {
          times = new Array[Long](room)
          passes(label) = times
        }
        times(frame) += record.gpuNsOf(row)
      }
      row += 1
    }
  }
}
