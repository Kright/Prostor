package me.kright.prostor.scene.question

import me.kright.gametools.util.CloseableScope
import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.scene.cull.{GroupOrder, MeshletBatch, MeshletsLeftOut, ObjectGroups}
import me.kright.prostor.scene.{SceneDraws, given}
import me.kright.prostor.vulkan.struct.GpuArray
import me.kright.prostor.vulkan.{VulkanBufferPart, VulkanCommandList, VulkanDevice, VulkanReadback}

import scala.collection.mutable.LongMap

/** What culling has found for some views, on its way to the CPU: which objects each sees, and by how many commands they are drawn.
 *
 * @param draws     are read by the constructor alone: once the list is over they are of another one
 * @param isOfDepth of the lists that the depth is drawn by */
private[scene] final class AskedLists(scope: CloseableScope, list: VulkanCommandList, draws: SceneDraws, isOfDepth: Boolean = false)(using VulkanDevice) {
  private val listCount = draws.allLists
  private val first = if (isOfDepth) draws.depthListOf(0) else 0
  private val viewCount = draws.listCount
  private val rowCount = draws.rowCount
  private val isEmpty = draws.selection.objectCount == 0
  private val seen = if (isEmpty) null else read(draws.seen.buffer.slice(0, draws.seenWords))
  private val lengths = if (isEmpty) null else read(draws.lengths.buffer.slice(0, listCount * rowCount))
  private val batchCount = draws.meshlets.room
  private val batches = if (isEmpty || batchCount == 0) null else read(draws.meshlets.batches.buffer.slice(0, batchCount))
  private val left = if (batches == null) null else read(draws.meshlets.leftOut.slice(0, listCount * (batchCount + 1)))
  /** by the slot of an object that goes by pieces, for each view */
  private lazy val leftOut = Array.tabulate(viewCount)(leftOutIn)
  private lazy val seenBits = GpuArray[Int](seen.nn.await())
  private lazy val lengthOf = GpuArray[Int](lengths.nn.await())

  def isSeen(view: Int, slot: Int): Boolean = {
    val place = slot % ObjectGroups.size
    (seenBits(2 * (slot / ObjectGroups.size * listCount + first + view) + (place >> 5)) >>> (place & 31) & 1) != 0
  }

  /** the commands of a bucket that are not blended */
  def drawsOf(view: Int, bucket: Int): Int = if (isEmpty) 0 else {
    val rows = (first + view) * rowCount
    lengthOf(rows + GroupOrder.rowOf(bucket, isSwitching = false)) + lengthOf(rows + GroupOrder.rowOf(bucket, isSwitching = true))
  }

  /** see [[AskedView.leftOutOf]] */
  def leftOutOf(view: Int, slot: Int): MeshletsLeftOut | Null = if (batches == null) null else leftOut(view).getOrNull(slot)

  private def leftOutIn(view: Int): LongMap[MeshletsLeftOut] = {
    val ofBatches = GpuArray[MeshletBatch](batches.nn.await())
    val ofLists = GpuArray[MeshletsLeftOut](left.nn.await())
    val sums = new LongMap[MeshletsLeftOut]()
    for (i <- FastRange(batchCount)) {
      val batch = ofBatches(i)
      if (batch.version != 0) {
        val own = ofLists((first + view) * (batchCount + 1) + i)
        val before = sums.getOrElse(batch.slot, MeshletsLeftOut.none)
        sums(batch.slot) = MeshletsLeftOut(before.meshlets + own.meshlets, before.triangles + own.triangles)
      }
    }
    sums
  }

  private def read(part: VulkanBufferPart): VulkanReadback = {
    val to = scope(new VulkanReadback("scene/question", part.bytes))
    list.read(part, to)
    to
  }
}
