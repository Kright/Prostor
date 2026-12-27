package me.kright.prostor.inspector

import me.kright.prostor.vulkan.{VulkanFrame, VulkanNode, VulkanNodes, VulkanRecord, sizeText}

import scala.collection.immutable.ArraySeq

/** Sums of frames and the text of their means. Frames are added as they are done: a whole history at once holds up the frame that does it. */
private[inspector] final class FrameMeans {
  private val nodes = new VulkanNodes
  private var count = 0
  private var periodNs, worstNs, cpuNs, awaitNs, gpuNs = 0L

  var pace = ""
  var parts = ""
  var rows = ArraySeq.empty[FrameTimesRow]

  def isEmpty: Boolean = count == 0

  def add(frame: VulkanFrame): Unit = {
    count += 1
    periodNs += frame.periodNs
    worstNs = Math.max(worstNs, frame.periodNs)
    cpuNs += frame.cpuNs
    awaitNs += frame.awaitNs
    gpuNs = VulkanRecord.sum(gpuNs, frame.gpuNs)
    nodes.add(frame.record)
  }

  /** the text is of the frames added since the last call, one at least */
  def refresh(): Unit = {
    pace = s"${NumberText.of(count * 1e9 / periodNs, digits = 0)} fps, ${NumberText.of(periodNs * 1e-6 / count, digits = 2)} ms, the worst ${NumberText.of(worstNs * 1e-6, digits = 2)}"
    parts = s"CPU ${meanMs(cpuNs)}  waiting ${meanMs(awaitNs)}  GPU ${meanMs(gpuNs)}"
    rows = rowsOf(nodes.root)

    nodes.reset()
    count = 0
    periodNs = 0
    worstNs = 0
    cpuNs = 0
    awaitNs = 0
    gpuNs = 0
  }

  private def rowsOf(parent: VulkanNode): ArraySeq[FrameTimesRow] = parent.children.iterator.map { node =>
    val isThere = node.rowCount > 0
    val bytes = bytesWithInside(node)
    FrameTimesRow(node.label,
      cpu = if (isThere) meanMs(node.cpuNs) else "",
      gpu = if (isThere) meanMs(node.gpuNs) else "",
      copied = if (bytes > 0) sizeText(Math.round(bytes.toDouble / count)) else "",
      inside = rowsOf(node))
  }.to(ArraySeq)

  private def bytesWithInside(node: VulkanNode): Long = node.bytes + node.children.map(bytesWithInside).sum

  private def meanMs(sumNs: Long): String = if (sumNs < 0) "-" else NumberText.of(sumNs * 1e-6 / count, digits = 3)
}
