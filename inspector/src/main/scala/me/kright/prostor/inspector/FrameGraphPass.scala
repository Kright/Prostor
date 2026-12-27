package me.kright.prostor.inspector

import me.kright.prostor.vulkan.{VulkanRecord, VulkanRowKind, VulkanRowUse}

import scala.collection.mutable.ArrayBuffer

/** A bracket, a copy, the uploads of a submit, or a scope around commands of one's own.
 *
 * @param scope the innermost around it; null for none
 * @param path  that of the scope and the label, with the number of the time when the frame has it again */
final class FrameGraphPass private[inspector](val scope: FrameGraphScope | Null, val label: String, val path: String, val kind: VulkanRowKind) {
  private[inspector] var index = 0
  private[inspector] var seenNs = 0L
  private var cpuSum, gpuSum = 0L
  private var times = 0

  private var meanCpuNs, meanGpuNs = 0L
  private var part = 0.0
  private[inspector] var drawCount, triangleCount, dispatchCount, byteCount = 0L
  private[inspector] val finds = ArrayBuffer[FrameGraphUse]()
  private[inspector] val leaves = ArrayBuffer[FrameGraphUse]()

  /** without the scope */
  val name: String = if (scope == null) path else path.substring(scope.path.length + 1).nn

  /** of a mean frame, [[VulkanRecord.unknown]] if nobody knows */
  def cpuNs: Long = meanCpuNs

  def gpuNs: Long = meanGpuNs

  /** of the GPU time of the frame, from 0 to 1 */
  def share: Double = part

  /** in the last frame that has it */
  def draws: Long = drawCount

  /** [[VulkanRecord.unknown]] when some of the draws are indirect */
  def triangles: Long = triangleCount

  def dispatches: Long = dispatchCount

  /** copied */
  def bytes: Long = byteCount

  /** the states it reads or draws over, in the order of its commands */
  def reads: collection.IndexedSeq[FrameGraphUse] = finds

  def writes: collection.IndexedSeq[FrameGraphUse] = leaves

  private[inspector] def beginFrame(ns: Long): Unit = {
    seenNs = ns
    times += 1
    drawCount = 0
    triangleCount = 0
    dispatchCount = 0
    byteCount = 0
    finds.clear()
    leaves.clear()
  }

  private[inspector] def timed(cpuNs: Long, gpuNs: Long): Unit = {
    cpuSum = VulkanRecord.sum(cpuSum, cpuNs)
    gpuSum = VulkanRecord.sum(gpuSum, gpuNs)
  }

  /** The means are those of the frames since the last call; without the pass in them they stay.
   *
   * @param ofFrameNs GPU time of all the frames */
  private[inspector] def refresh(frames: Int, ofFrameNs: Long): Unit = {
    if (times == 0) return
    meanCpuNs = if (cpuSum < 0) VulkanRecord.unknown else cpuSum / frames
    meanGpuNs = if (gpuSum < 0) VulkanRecord.unknown else gpuSum / frames
    part = if (gpuSum <= 0 || ofFrameNs <= 0) 0.0 else Math.min(gpuSum.toDouble / ofFrameNs, 1.0)
    times = 0
    cpuSum = 0
    gpuSum = 0
  }

  private[inspector] def add(uses: ArrayBuffer[FrameGraphUse], state: FrameGraphState, use: VulkanRowUse): Unit = {
    var i = 0
    while (i < uses.length) {
      if ((uses(i).state eq state) && uses(i).use == use) return
      i += 1
    }
    uses += FrameGraphUse(state, use)
  }

  override def toString: String = path
}
