package me.kright.prostor.examples.city

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.scenery.LoopTime
import me.kright.prostor.vulkan.{VulkanFrame, VulkanRecord}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** What the turns of a loop and the frames of its app took, ms. */
final class FrameTally(app: ProstorApp) {
  /** of the loop, by the clock and on a core; of the card, and from one frame to the next */
  val loopMs, coreMs, cardMs, periodMs = ArrayBuffer[Double]()
  private var counted = 0L

  /** @return the frames that the card has done since the last turn */
  def add(turn: LoopTime): ArraySeq[VulkanFrame] = {
    loopMs += turn.ms
    coreMs += turn.ofCore
    val history = app.frames.history
    val done = ArraySeq.from((0 until history.length).map(history(_)).filter(_.number > counted))
    for (frame <- done) {
      counted = Math.max(counted, frame.number)
      if (frame.gpuNs != VulkanRecord.unknown) cardMs += frame.gpuNs * 1e-6
      if (frame.periodNs != VulkanRecord.unknown) periodMs += frame.periodNs * 1e-6
    }
    done
  }

  def clear(): Unit = ArraySeq(loopMs, coreMs, cardMs, periodMs).foreach(_.clear())
}


object FrameTally {
  def spread(ms: ArrayBuffer[Double]): String = {
    val sorted = ms.sorted
    if (sorted.isEmpty) "–" else f"${sorted(sorted.length / 2)}%.2f ms, 99 %% ${sorted(sorted.length * 99 / 100)}%.2f, the longest ${sorted.takeRight(3).reverse.map(ms => f"$ms%.1f").mkString(" ")}"
  }
}
