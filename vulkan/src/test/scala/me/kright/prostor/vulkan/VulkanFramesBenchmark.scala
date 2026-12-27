package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestRecords.nested

import scala.collection.immutable.ArraySeq

/** What the history of frames costs the CPU, without a device: a frame of a few lists taken over and ended, its report and its text, the
 * times of all frames kept. */
object VulkanFramesBenchmark {
  private val lists = 4
  private val rounds = 4_000

  def main(args: Array[String]): Unit = {
    println(s"ns, the median of ${rounds / 2} frames of $lists lists, 120 frames kept")
    println("%8s %10s %10s %10s %10s".format("rows", "kept", "report", "text", "timings"))
    for (rows <- Seq(16, 128, 1024)) {
      val history = new VulkanFrameHistory(capacity = 120)
      val records = ArraySeq.fill(lists)(nested(Seq.tabulate(rows / lists / 2)(i => s"pass ${i % 16}")*))
      val measured = Seq.tabulate(rounds)(i => measure(history, records, VulkanTicket(i + 1))).drop(rounds / 2)
      val medians = measured.transpose.map(values => values.sorted.apply(values.size / 2))
      println("%8d %10d %10d %10d %10d".format(rows +: medians*))
    }
  }

  private def measure(history: VulkanFrameHistory, records: ArraySeq[VulkanRecord], ticket: VulkanTicket): Seq[Long] = {
    val begun = System.nanoTime()
    var i = 0
    while (i < records.length) {
      history.add(records(i), ticket)
      i += 1
    }
    history.end(ticket, cpuBeginNs = begun, awaitNs = 0)
    history.advance(ticket)
    val kept = System.nanoTime()
    val report = VulkanReport.of(history.completed.nn)
    val reported = System.nanoTime()
    val length = report.text.length
    val written = System.nanoTime()
    val passes = history.timings.root.children.length
    val timed = System.nanoTime()
    require(length > 0 && passes > 0)
    Seq(kept - begun, reported - kept, written - reported, timed - written)
  }
}
