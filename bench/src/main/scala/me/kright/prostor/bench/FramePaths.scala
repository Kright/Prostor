package me.kright.prostor.bench

import me.kright.prostor.vulkan.VulkanReport

import scala.collection.immutable.ArraySeq

/** the labels of rows with those around them, `scene/depth`: a pass is found by it in another frame */
object FramePaths {
  def of(report: VulkanReport): ArraySeq[String] = {
    val paths = new Array[String](report.rows.length)
    for ((row, i) <- report.rows.zipWithIndex) paths(i) = if (row.parent < 0) row.label else s"${paths(row.parent)}/${row.label}"
    ArraySeq.unsafeWrapArray(paths)
  }
}
