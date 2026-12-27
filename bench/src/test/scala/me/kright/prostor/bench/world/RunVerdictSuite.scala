package me.kright.prostor.bench.world

import org.scalatest.funsuite.AnyFunSuiteLike

class RunVerdictSuite extends AnyFunSuiteLike {
  private val periodNs = 10_000_000L

  /** frames that begin with the refreshes 0, 1, 2 …
   *
   * @param cpuMs of a frame, 2 if it says nothing
   * @param gpuMs the same, after the CPU is done */
  private def verdict(count: Int)(cpuMs: PartialFunction[Int, Int])(gpuMs: PartialFunction[Int, Int]): RunVerdict = {
    val trace = new FrameTrace(room = count)
    val refreshes = new Refreshes(hz = 100, startNs = 5)
    val light = new Array[Long](count)
    trace.passes("light") = light
    trace.passes("depth") = Array.fill(count)(1_000_000L)
    var refresh = 0L
    var cardFree = 0L
    for (i <- 0 until count) {
      val cpuNs = cpuMs.applyOrElse(i, _ => 2) * 1_000_000L
      trace.begunNs(i) = refreshes.beginNs(refresh)
      trace.drawNs(i) = cpuNs
      trace.gpuNs(i) = gpuMs.applyOrElse(i, _ => 3) * 1_000_000L
      light(i) = trace.gpuNs(i) - 1_000_000
      val sent = trace.begunNs(i) + cpuNs
      cardFree = Math.max(cardFree, sent) + trace.gpuNs(i)
      trace.doneNs(i) = cardFree
      trace.count += 1
      refresh = Math.max(refresh + 1, refreshes.from(sent))
    }
    new RunVerdict(trace, refreshes)
  }

  test("frames in time are shown one a refresh") {
    val even = verdict(50)(PartialFunction.empty)(PartialFunction.empty)
    assert(even.medianMs == 10 && even.longestMs == 10 && even.missed == 0 && even.hitches.isEmpty && even.isEven)
  }

  test("a long turn of the loop is a hitch of the CPU, a long pass one of the card") {
    val byLoop = verdict(50) { case 20 => 34 }(PartialFunction.empty)
    assert(byLoop.hitches.map(hitch => (hitch.frame, hitch.refreshes)) == Seq((20, 4)))
    assert(byLoop.hitches.head.why.startsWith("CPU 34.0 ms, of it draw") && !byLoop.isEven && byLoop.longestMs == 40)

    val byCard = verdict(50)(PartialFunction.empty) { case 20 => 34 }
    assert(byCard.hitches.head.frame == 20 && byCard.hitches.head.refreshes == 4)
    assert(byCard.hitches.head.why.startsWith("card 34.0 ms, of it light 31.0 more"), byCard.hitches.head)
  }

  test("a gap longer than all work of its frames is not laid on them") {
    val trace = new FrameTrace(room = 20)
    val refreshes = new Refreshes(hz = 100, startNs = 0)
    for (i <- 0 until 20) {
      val refresh = if (i < 10) i else i + 4
      trace.begunNs(i) = refreshes.beginNs(refresh)
      trace.drawNs(i) = if (i == 10) 4_000_000 else 1_000_000
      trace.gpuNs(i) = 1_000_000
      trace.doneNs(i) = trace.begunNs(i) + trace.drawNs(i) + trace.gpuNs(i)
      trace.count += 1
    }
    val hitches = new RunVerdict(trace, refreshes).hitches
    assert(hitches.map(_.refreshes) == Seq(5))
    assert(hitches.head.why.startsWith("loop and card together took only 5.0 ms"), hitches.head)
  }

  test("one refresh missed is a hitch, and stays within twice the median") {
    val once = verdict(50) { case 20 => 9 }(PartialFunction.empty)
    assert(once.missed == 1 && once.longestMs == 20 && once.isEven)
  }

  test("frames done together are shown one after another") {
    val refreshes = new Refreshes(hz = 100, startNs = 0)
    assert(refreshes.showing(Array(1, periodNs, periodNs + 1, periodNs + 2), count = 4).toSeq == Seq(1, 2, 3, 4))
  }
}
