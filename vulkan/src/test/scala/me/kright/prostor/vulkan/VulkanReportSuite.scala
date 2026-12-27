package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestRecords.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class VulkanReportSuite extends AnyFunSuite {
  test("a report keeps what its frame has forgotten") {
    val history = new VulkanFrameHistory(capacity = 1)
    val record = new VulkanRecord(stamps = null)
    VulkanTestRecords.scope(record, "a", gpuNs = 10)(VulkanTestRecords.scope(record, "in a", gpuNs = 4) {
      record.drawn(triangles = 7)
      record.dispatched()
      record.drawn(triangles = 7)
      record.waited(barriers = 5)
    })
    history.add(record, VulkanTicket(1))
    history.end(VulkanTicket(1), cpuBeginNs = 100, awaitNs = 7)
    history.advance(VulkanTicket(1))
    val frame = history.completed.nn
    val report = VulkanReport.of(frame)
    val same = VulkanReport.of(frame)
    assert(report.rows.map(row => (row.label, row.parent, row.gpuNs)) == Seq(("a", -1, 10), ("in a", 0, 4)))
    assert(report.rows.map(row => (row.draws, row.triangles, row.dispatches, row.barriers)) == Seq((0, 0, 0, 0), (2, 14, 1, 5)))
    assert(report.rows.map(_.cpuNs) == Seq(0, 1).map(frame.record.cpuNsOf) && report.awaitNs == 7 && report.cpuBeginNs == 100)

    for (i <- 2 to 4) {
      history.add(nested("b", "c"), VulkanTicket(i))
      history.end(VulkanTicket(i), cpuBeginNs = 100, awaitNs = 0)
      history.advance(VulkanTicket(i))
    }
    assert(report == same && labelsOf(frame.record).head == "b")
  }

  test("sizes are told in thousands, as the panels tell them") {
    assert(Seq(0L, 999L, 1000L, 131_072L, 4L << 20, 5_250_000_000L).map(sizeText) == Seq("0 B", "999 B", "1.0 kB", "131.1 kB", "4.2 MB", "5.25 GB"))
  }

  test("the text has a line for the frame and one for each row") {
    def row(kind: VulkanRowKind, label: String, parent: Int, cpuNs: Long, gpuNs: Long, bytes: Long = 0, copies: Long = 0,
            draws: Long = 0, triangles: Long = 0, dispatches: Long = 0, barriers: Long = 0) = {
      VulkanReportRow(kind, label, parent, cpuBeginNs = 0, cpuNs, gpuNs, bytes, copies, draws, triangles, dispatches, barriers)
    }

    val report = VulkanReport(number = 812, listCount = 2, cpuBeginNs = 0, periodNs = 16_667_000, awaitNs = 13_204_000, cpuNs = 1_421_000, gpuNs = 9_810_400,
      rows = ArraySeq(
        row(VulkanRowKind.Uploads, "uploads", parent = -1, cpuNs = -1, gpuNs = 212_000, bytes = 3 << 20, copies = 3, barriers = 2),
        row(VulkanRowKind.Scope, "picture", parent = -1, cpuNs = 640_000, gpuNs = 9_598_400),
        row(VulkanRowKind.Render, "bloom", parent = 1, cpuNs = 310_000, gpuNs = 1_200_000, draws = 12, triangles = 420, barriers = 3),
        row(VulkanRowKind.Read, "meter", parent = 2, cpuNs = 4_000, gpuNs = 9_000, bytes = 256, copies = 1),
        row(VulkanRowKind.Compute, "tone", parent = 1, cpuNs = 20_000, gpuNs = -1, dispatches = 1)))
    assert(report.text ==
      """frame 812, ms: period 16.667, await 13.204, cpu 1.421, gpu 9.810; lists: 2
        |   cpu ms    gpu ms         copied  row
        |        -     0.212    3.1 MB in 3  uploads  (barriers 2)
        |    0.640     9.598                 picture
        |    0.310     1.200                   bloom  (draws 12, triangles 420, barriers 3)
        |    0.004     0.009          256 B      meter
        |    0.020         -                   tone  (dispatches 1)""".stripMargin)
  }
}
