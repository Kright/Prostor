package me.kright.prostor.bench.world

import scala.collection.immutable.ArraySeq

/** What a display would have shown of a run, and what made it late. */
final class RunVerdict(val trace: FrameTrace, val refreshes: Refreshes) {
  private val count = trace.count
  private val shown = refreshes.showing(trace.doneNs, count)
  private val cpu = ArraySeq.tabulate(count)(trace.cpuNs)
  private val gpu = ArraySeq.tabulate(count)(trace.gpuNs(_))
  /** how long each frame but the last stood, in refreshes */
  private val stood = ArraySeq.tabulate(Math.max(count - 1, 0))(i => (shown(i + 1) - shown(i)).toInt)

  val medianMs: Double = RunVerdict.median(stood.map(_.toLong)) * refreshes.periodNs / 1e6
  val longestMs: Double = stood.maxOption.getOrElse(0) * refreshes.periodNs / 1e6
  /** refreshes that had nothing new to show */
  val missed: Int = stood.map(_ - 1).sum

  val hitches: ArraySeq[FrameHitch] = stood.zipWithIndex.collect { case (refreshesOf, i) if refreshesOf > 1 =>
    FrameHitch(i + 1, (trace.begunNs(i + 1) - trace.begunNs(0)) / 1e9, refreshesOf, why(i + 1, refreshesOf))
  }

  /** no frame stands longer than twice the median */
  def isEven: Boolean = longestMs <= 2 * medianMs * 1.001

  def cpuLine: String = RunVerdict.spread(cpu)

  def gpuLine: String = RunVerdict.spread(gpu)

  /** That frame, or the one before it, which held it up. */
  private def why(frame: Int, stoodFor: Int): String = {
    val (cpuMedian, gpuMedian) = (RunVerdict.median(cpu), RunVerdict.median(gpu))

    def more(of: ArraySeq[Long], median: Long): (Long, Int) = ArraySeq(frame - 1, frame).map(i => (of(i) - median, i)).maxBy(_._1)

    def before(at: Int): String = if (at == frame) "" else "the frame before it: "

    val (cpuMore, atCpu) = more(cpu, cpuMedian)
    val (gpuMore, atGpu) = more(gpu, gpuMedian)
    val longest = Math.max(cpu(frame - 1) + gpu(frame - 1), cpu(frame) + gpu(frame))
    if (Math.max(cpuMore, gpuMore) < 0.1 * refreshes.periodNs || longest < (stoodFor - 2) * refreshes.periodNs) {
      f"loop and card together took only ${longest / 1e6}%.1f ms: a thread was woken late"
    }
    else if (cpuMore >= gpuMore) {
      val parts = ArraySeq(
        "nextFrame" -> (trace.nextNs(atCpu) - trace.awaitNs(atCpu)),
        "the holder of tiles" -> trace.followNs(atCpu),
        "draw" -> trace.drawNs(atCpu))
      val (part, ns) = parts.maxBy(_._2)
      val collector = trace.collectorMs(atCpu)
      f"${before(atCpu)}CPU ${cpu(atCpu) / 1e6}%.1f ms, of it $part ${ns / 1e6}%.1f" + (if (collector > 0) s", the garbage collector $collector" else "")
    } else {
      val grown = trace.passes.iterator.map((label, times) => (label, times(atGpu) - RunVerdict.median(ArraySeq.unsafeWrapArray(times.take(count))))).maxByOption(_._2)
      f"${before(atGpu)}card ${gpu(atGpu) / 1e6}%.1f ms" + grown.fold("")((label, ns) => f", of it $label ${ns / 1e6}%.1f more than usual")
    }
  }
}


private object RunVerdict {
  def median(of: ArraySeq[Long]): Long = if (of.isEmpty) 0 else of.sorted.apply(of.size / 2)

  def spread(ns: ArraySeq[Long]): String = {
    val sorted = ns.sorted

    def at(share: Double): Double = if (sorted.isEmpty) 0 else sorted(Math.min((sorted.size * share).toInt, sorted.size - 1)) / 1e6

    f"median ${at(0.5)}%.2f ms, of 99 in 100 ${at(0.99)}%.2f, longest ${at(1)}%.2f"
  }
}
