package me.kright.prostor.inspector

import me.kright.prostor.vulkan.{VulkanRecord, VulkanRowUse, sizeText}

import java.util.Locale
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** A graph for who has no eyes, a line a pass and a line a resource. */
private[inspector] object FrameGraphText {
  /** the largest of the resources; the rest is one line */
  private inline val mostResources = 24
  /** of the same first name and use in a line; more are counted */
  private inline val mostAlike = 3

  def of(graph: FrameGraph): String = {
    val lines = ArrayBuffer[String]()
    val (images, buffers) = graph.resources.partition(_.image != null)
    lines += s"frame ${graph.number}, ms: gpu ${NumberText.ms(graph.gpuNs)}, cpu ${NumberText.ms(graph.cpuNs)}; ${graph.passes.length} passes, ${sumOf(images)} images, ${sumOf(buffers)} buffers"
    lines += "   gpu ms    cpu ms  pass: what it reads -> what it leaves"
    for (pass <- graph.passes) {
      lines += "%9s %9s  %s%s: %s -> %s".formatLocal(Locale.ROOT, NumberText.ms(pass.gpuNs), NumberText.ms(pass.cpuNs), pass.path, countsOf(pass), listOf(pass.reads, marksMaybe = true), listOf(pass.writes, marksMaybe = false))
    }
    if (!graph.hasUses) lines += "nobody has observed the queue, so what the passes read and leave was not recorded"
    val largest = graph.resources.to(ArraySeq).sortBy(-_.bytes)
    for (resource <- largest.take(mostResources)) lines += s"${sizeText(resource.bytes)}  ${resource.label}: ${resource.resource.shape}"
    if (largest.length > mostResources) lines += s"${sumOf(largest.drop(mostResources))} more"
    lines.mkString("\n")
  }

  def wordOf(use: VulkanRowUse): String = use match {
    case VulkanRowUse.Draws => "draws"
    case VulkanRowUse.Continues => "draws over"
    case VulkanRowUse.Resolves => "resolves"
    case VulkanRowUse.Writes => "writes"
    case VulkanRowUse.Reads => "reads"
    case VulkanRowUse.Samples => "samples"
    case VulkanRowUse.CopiesFrom => "copies"
    case VulkanRowUse.CopiesInto => "copies into"
  }

  /** `3 of 12.0 MB` */
  def sumOf(resources: Iterable[FrameGraphResource]): String =
    s"${resources.size} of ${sizeText(resources.iterator.map(_.bytes).sum)}"

  private def countsOf(pass: FrameGraphPass): String = {
    val triangles = if (pass.triangles == VulkanRecord.unknown) "triangles by the GPU" else NumberText.counted(pass.triangles, "triangle", "triangles")
    val words = ArraySeq(
      if (pass.draws > 0) s"${NumberText.counted(pass.draws, "draw", "draws")}, $triangles" else "",
      if (pass.dispatches > 0) NumberText.counted(pass.dispatches, "dispatch", "dispatches") else "",
      if (pass.bytes > 0) sizeText(pass.bytes) else "").filter(_.nonEmpty)
    if (words.isEmpty) "" else words.mkString(" (", ", ", ")")
  }

  /** @param marksMaybe by ? what a shader writes over, for whether it reads it nobody tells */
  private def listOf(uses: collection.IndexedSeq[FrameGraphUse], marksMaybe: Boolean): String = {
    val states = uses.iterator.map(_.state).distinct.toArray
    val names = states.groupBy(state => FrameRowPaths.firstOf(state.resource.label))
    val words = ArrayBuffer[String]()
    for (first <- states.iterator.map(state => FrameRowPaths.firstOf(state.resource.label)).distinct) {
      val alike = names(first)
      if (alike.length > mostAlike) words += s"$first/… x${alike.length}"
      else for (state <- alike) words += (if (marksMaybe && !uses.exists(use => use.state == state && use.use.reads)) s"${state.resource.label}?" else state.resource.label)
    }
    if (words.isEmpty) "nothing" else words.mkString(", ")
  }
}
