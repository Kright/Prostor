package me.kright.prostor.vulkan

import scala.collection.mutable.ArrayBuffer

/** The rows of one label under one parent, with the sums of their times and of what they have copied. A time is [[VulkanRecord.unknown]] if
 * that of any of the rows is. */
final class VulkanNode private[vulkan](val label: String, val parent: VulkanNode | Null) {
  private val made = ArrayBuffer[VulkanNode]()
  private var rows = 0L
  private var cpuSum = 0L
  private var gpuSum = 0L
  private var byteSum = 0L

  /** in the order they were first met */
  def children: collection.IndexedSeq[VulkanNode] = made

  def rowCount: Long = rows

  def cpuNs: Long = cpuSum

  def gpuNs: Long = gpuSum

  /** copied by the rows themselves, without those inside */
  def bytes: Long = byteSum

  /** the labels from the root through / */
  def path: String = if (parent == null || parent.parent == null) label else s"${parent.path}/$label"

  override def toString: String = path

  private[vulkan] def child(label: String): VulkanNode = {
    var i = 0
    while (i < made.length) {
      if (made(i).label == label) return made(i)
      i += 1
    }
    val child = new VulkanNode(label, this)
    made += child
    child
  }

  private[vulkan] def add(cpuNs: Long, gpuNs: Long, bytes: Long): Unit = {
    rows += 1
    cpuSum = VulkanRecord.sum(cpuSum, cpuNs)
    gpuSum = VulkanRecord.sum(gpuSum, gpuNs)
    byteSum += bytes
  }

  private[vulkan] def reset(): Unit = {
    rows = 0
    cpuSum = 0
    gpuSum = 0
    byteSum = 0
    var i = 0
    while (i < made.length) {
      made(i).reset()
      i += 1
    }
  }
}
