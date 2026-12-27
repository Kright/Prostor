package me.kright.prostor.inspector

import me.kright.prostor.vulkan.{VulkanRecord, VulkanRowKind}

import scala.collection.mutable

/** Names the passes of a frame by the path of their labels, the second of one path by `#2`: so the same pass is found in the next frame, and in a
 * list that is being recorded. */
private[inspector] final class FrameRowPaths {
  private val counts = mutable.HashMap[String, Int]()
  private val scopes = mutable.HashMap[String, FrameGraphScope]()
  /** of the rows of each list */
  private val known = new java.util.IdentityHashMap[VulkanRecord, mutable.HashMap[Int, FrameGraphScope]]()

  /** the next frame begins */
  def begin(): Unit = {
    counts.clear()
    known.clear()
  }

  /** the scope around the row; null for none. Rows are asked for in their order. */
  def scopeOf(record: VulkanRecord, row: Int): FrameGraphScope | Null = {
    val parent = record.parentOf(row)
    if (parent < 0) null else known.computeIfAbsent(record, _ => mutable.HashMap()).getOrElseUpdate(parent, named(record, parent))
  }

  /** of a pass, once a frame */
  def pathOf(record: VulkanRecord, row: Int): String = numbered(scopeOf(record, row), record.labelOf(row))

  def clear(): Unit = {
    begin()
    scopes.clear()
  }

  private def named(record: VulkanRecord, row: Int): FrameGraphScope = {
    val around = scopeOf(record, row)
    val label = record.labelOf(row)
    val path = numbered(around, label)
    scopes.getOrElseUpdate(path, new FrameGraphScope(around, label, path, if (around == null) label else s"${around.group}/$label"))
  }

  private def numbered(around: FrameGraphScope | Null, label: String): String = {
    val path = if (around == null) label else s"${around.path}/$label"
    val count = counts.getOrElse(path, 0) + 1
    counts(path) = count
    if (count == 1) path else s"$path #$count"
  }
}


private[inspector] object FrameRowPaths {
  /** `sky` of `sky/aerial` */
  def firstOf(label: String): String = {
    val end = label.indexOf('/')
    if (end < 0) label else label.substring(0, end).nn
  }

  /** Of the row itself, or of the bracket it is a part of; -1 for a scope around passes. A scope with commands of one's own is a pass. */
  def passOf(record: VulkanRecord, row: Int): Int = {
    var pass = -1
    var each = row
    while (each >= 0) {
      if (record.kindOf(each) != VulkanRowKind.Scope) pass = each
      each = record.parentOf(each)
    }
    pass
  }
}
