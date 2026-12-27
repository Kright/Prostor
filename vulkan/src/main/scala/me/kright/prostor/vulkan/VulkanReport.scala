package me.kright.prostor.vulkan

import java.util.Locale
import scala.collection.immutable.ArraySeq

/** A copy of a [[VulkanFrame]] to keep, on any thread, by the same names. Plain data: a tool makes JSON of its fields.
 *
 * @param listCount those of the uploads too */
final case class VulkanReport(number: Long,
                              listCount: Int,
                              cpuBeginNs: Long,
                              periodNs: Long,
                              awaitNs: Long,
                              cpuNs: Long,
                              gpuNs: Long,
                              rows: ArraySeq[VulkanReportRow]) derives CanEqual {
  /** a line for the frame and one for each row, those inside another are indented */
  def text: String = {
    val depths = new Array[Int](rows.length)
    val lines = rows.indices.map { i =>
      val row = rows(i)
      if (row.parent >= 0) depths(i) = depths(row.parent) + 1
      VulkanReport.line(VulkanReport.ms(row.cpuNs), VulkanReport.ms(row.gpuNs), VulkanReport.copied(row), "  " * depths(i) + row.label + VulkanReport.counted(row))
    }
    val times = Seq("period" -> periodNs, "await" -> awaitNs, "cpu" -> cpuNs, "gpu" -> gpuNs).map((name, ns) => s"$name ${VulkanReport.ms(ns)}")
    (s"frame $number, ms: ${times.mkString(", ")}; lists: $listCount" +: VulkanReport.line("cpu ms", "gpu ms", "copied", "row") +: lines).mkString("\n")
  }
}


object VulkanReport {
  def of(frame: VulkanFrame): VulkanReport = {
    val record = frame.record
    val rows = ArraySeq.tabulate(record.rowCount) { row =>
      VulkanReportRow(
        kind = record.kindOf(row),
        label = record.labelOf(row),
        parent = record.parentOf(row),
        cpuBeginNs = record.cpuBeginNsOf(row),
        cpuNs = record.cpuNsOf(row),
        gpuNs = record.gpuNsOf(row),
        bytes = record.bytesOf(row),
        copies = record.copiesOf(row),
        draws = record.drawsOf(row),
        triangles = record.trianglesOf(row),
        dispatches = record.dispatchesOf(row),
        barriers = record.barriersOf(row))
    }
    VulkanReport(frame.number, frame.listCount, frame.cpuBeginNs, frame.periodNs, frame.awaitNs, frame.cpuNs, frame.gpuNs, rows)
  }

  private def ms(ns: Long): String = if (ns == VulkanRecord.unknown) "-" else "%.3f".formatLocal(Locale.ROOT, ns / 1e6)

  private def copied(row: VulkanReportRow): String = row.copies match {
    case 0 => ""
    case 1 => sizeText(row.bytes)
    case copies => s"${sizeText(row.bytes)} in $copies"
  }

  /** what is known and not zero */
  private def counted(row: VulkanReportRow): String = {
    val counts = Seq("draws" -> row.draws, "triangles" -> row.triangles, "dispatches" -> row.dispatches, "barriers" -> row.barriers).filter((_, count) => count > 0)
    if (counts.isEmpty) "" else counts.map((name, count) => s"$name $count").mkString("  (", ", ", ")")
  }

  private def line(cpu: String, gpu: String, copied: String, label: String): String = "%9s %9s %14s  %s".format(cpu, gpu, copied, label)
}
