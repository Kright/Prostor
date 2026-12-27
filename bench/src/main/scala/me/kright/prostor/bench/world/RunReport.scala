package me.kright.prostor.bench.world

import scala.collection.immutable.ArraySeq

/** @param failures what could not be loaded */
final class RunReport(verdict: RunVerdict, memory: ArraySeq[MemorySample], failures: ArraySeq[String], budget: Long) {
  private val trace = verdict.trace
  private val startNs = trace.begunNs(0)
  private val lateFrames = ArraySeq.range(0, trace.count).filter(trace.missing(_) > 0)
  private val mostOnCard = memory.map(_.cardBytes).maxOption.getOrElse(0L)
  private val mostBeside = memory.map(_.besideBytes).maxOption.getOrElse(0L)
  private val leastRoom = memory.map(_.roomBytes).minOption.getOrElse(Long.MaxValue)
  private val others = memory.map(_.others)

  /** a line each for what is as it should be too
   *
   * @return whether all is */
  def tell(line: String => Unit): Boolean = {
    line(f"  shown: ${trace.count} frames at ${verdict.refreshes.hz}%.0f Hz, each for ${verdict.medianMs}%.1f ms in the median, the longest for ${verdict.longestMs}%.1f; " +
      f"${verdict.missed} refreshes had nothing new, in ${verdict.hitches.size} hitches")
    for (hitch <- verdict.hitches.sortBy(-_.refreshes).take(8)) line(f"    at ${hitch.seconds}%5.1f s ${hitch.refreshes}%3d refreshes: ${hitch.why}")
    line(s"  loop: ${verdict.cpuLine}")
    line(s"  card: ${verdict.gpuLine}")
    val othersShare = others.sum / Math.max(others.size, 1)
    line(f"  other programs took ${100 * othersShare}%.0f %% of the processors" + (if (othersShare > RunReport.othersMost) ": BUSY, hitches may be theirs, to be repeated" else ""))
    if (leastRoom < budget) line(s"  other programs took the card too: the driver left ${leastRoom >> 20} MB of ${budget >> 20} at the least, so nothing here is to be believed")
    line("  second   MB on the card: the driver's, ours   ours beside it   late tiles   refreshes missed")
    val seconds = (trace.begunNs(trace.count - 1) - startNs) / 1e9
    for (from <- BigDecimal(0) to BigDecimal(seconds) by 5) tellPart(line, from.toDouble)

    val isWithin = mostOnCard <= budget && mostBeside <= RunReport.besideUsual
    if (!verdict.isEven) line(f"  UNEVEN: a frame stood ${verdict.longestMs}%.1f ms, over twice the median")
    if (lateFrames.nonEmpty) line(f"  LATE: tiles within ${WorldLoop.near}%.0f m were not there in ${lateFrames.size} frames of ${trace.count}, ${lateFrames.map(trace.missing(_)).max} at once at most, " +
      f"the last at ${(trace.begunNs(lateFrames.last) - startNs) / 1e9}%.1f s")
    if (mostOnCard > budget) line(s"  OVER THE BUDGET: ${mostOnCard >> 20} MB of ${budget >> 20}")
    if (mostBeside > RunReport.besideUsual) line(s"  OUT OF ROOM: ${mostBeside >> 20} MB lie in the memory of the computer, where ${RunReport.besideUsual >> 20} are usual at most: the card reads them over the bus")
    if (failures.nonEmpty) line(s"  NOT LOADED: ${failures.size} times, first ${failures.head}")
    val isWell = verdict.isEven && lateFrames.isEmpty && isWithin && failures.isEmpty
    if (isWell) line("  well: even, nothing late, within the budget")
    isWell
  }

  private def tellPart(line: String => Unit, from: Double): Unit = {
    def isIn(timeNs: Long): Boolean = timeNs >= startNs + from * 1e9 && timeNs < startNs + (from + 5) * 1e9

    val samples = memory.filter(sample => isIn(sample.timeNs))
    val frames = ArraySeq.range(0, trace.count).filter(i => isIn(trace.begunNs(i)))
    if (samples.nonEmpty && frames.nonEmpty) line(f"  $from%6.0f   ${samples.map(_.driverBytes).max >> 20}%28d ${samples.map(_.cardBytes).max >> 20}%5d" +
      f"   ${samples.map(_.besideBytes).max >> 20}%14d   ${frames.map(trace.missing(_)).max}%10d   ${verdict.hitches.filter(hitch => frames.contains(hitch.frame)).map(_.refreshes - 1).sum}%16d")
  }
}


private object RunReport {
  /** of staging and of what the CPU writes each frame */
  val besideUsual: Long = 256L << 20
  /** a share of the processors: beyond it a late thread may be the work of others */
  inline val othersMost = 0.25
}
