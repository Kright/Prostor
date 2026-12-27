package me.kright.prostor.scene.cull

import me.kright.prostor.scene.gpu.ScratchBuffer
import me.kright.prostor.scene.SceneDraws
import me.kright.prostor.vulkan.struct.{GpuOutput, GpuStruct}
import me.kright.prostor.vulkan.{VulkanBuffer, VulkanDevice}

import scala.collection.immutable.ArraySeq

/** What a [[SceneDraws]] has beside its lists for objects that go by pieces: [[MeshletFrame]] tells of each buffer. */
private[scene] final class MeshletDraws(draws: SceneDraws)(using device: VulkanDevice) extends AutoCloseable {
  /** those of the views, in their order; empty: all is drawn whole */
  var eyes: ArraySeq[PyramidView] = PyramidView.none
  /** what is left out is counted, for a question */
  var isCounted = false
  /** for batches */
  private var batchRoom = 0

  val starts: ScratchBuffer[Int] = new ScratchBuffer("scene/meshlets/starts")
  val firsts: ScratchBuffer[Int] = new ScratchBuffer("scene/meshlets/firsts")
  val batches: ScratchBuffer[MeshletBatch] = new ScratchBuffer("scene/meshlets/batches")
  val bits: ScratchBuffer[Int] = new ScratchBuffer("scene/meshlets/bits")
  val runs: ScratchBuffer[Int] = new ScratchBuffer("scene/meshlets/runs")
  val gaps: ScratchBuffer[Int] = new ScratchBuffer("scene/meshlets/gaps")
  private val left = new ScratchBuffer[MeshletsLeftOut]("scene/meshlets/left_out")

  /** some objects may go by pieces */
  def isOn: Boolean = room > 0

  /** 0: all is drawn whole */
  def room: Int = batchRoom

  /** of the pieces of a bucket, at most, where [[isOn]] */
  def commandsOf(bucket: Int): Int = draws.selection.meshlets.roomOf(bucket) * MeshletBatch.mostRuns

  /** of pieces in the rows below `row`, at most, where [[isOn]] */
  def commandsBefore(row: Int): Int = {
    val bucket = GroupOrder.bucketOf(row)
    draws.selection.meshlets.first(bucket) * MeshletBatch.mostRuns + (if (GroupOrder.isSwitching(row)) commandsOf(bucket) else 0)
  }

  def leftOut: VulkanBuffer[MeshletsLeftOut] = left.buffer

  /** a place that nobody reads where nothing is counted */
  def leftOutOutput: GpuOutput[MeshletsLeftOut] = if (isCounted) left.buffer.output else GpuOutput(runs.buffer.address.bits)

  /** after the lists of `draws` are known
   *
   * @param mostPlaces for batches in the list of objects */
  def begin(eyes: ArraySeq[PyramidView], isCounted: Boolean, mostPlaces: Int): Unit = {
    val seen = draws.selection
    val wanted = seen.meshlets.room
    batchRoom = if (eyes.isEmpty || wanted > mostPlaces || !device.countsDraws(draws.commandsWith(MeshletDraws.rounded(wanted)))) 0 else wanted
    this.eyes = eyes
    this.isCounted = isCounted
    if (isOn) {
      val groups = ObjectGroups.countFor(seen.objectRoom)
      val ofLists = draws.allLists * (roundedRoom + 1)
      starts.fit((seen.bucketCount + 1) * groups + seen.bucketCount)
      firsts.fit(groups * ObjectGroups.size)
      batches.fit(roundedRoom + 1)
      bits.fit(2 * ofLists)
      runs.fit(ofLists + draws.allLists)
      gaps.fit(ofLists)
      if (isCounted) left.fit(ofLists)
    }
  }

  /** buffers of so many do not grow with every mesh that comes */
  def roundedRoom: Int = MeshletDraws.rounded(room)

  override def close(): Unit = {
    starts.close()
    firsts.close()
    batches.close()
    bits.close()
    runs.close()
    gaps.close()
    left.close()
  }
}


private[scene] object MeshletDraws {
  private def rounded(room: Int): Int = if (room > 0) Math.max(Integer.highestOneBit(room - 1) * 2, MeshletBatch.size) else 0
}
