package me.kright.prostor.voices

import me.kright.prostor.sound.SoundBlock

/** One machine after another without a click: the next one runs unheard until its hollows ring, then the two are crossfaded.
 * Two run at most, however often another is asked for: the newest waits until the fade is over, and those between are never heard. */
private[voices] final class MachineChange[M <: VoiceMachine[M]](first: M, outputs: Int) {
  /** set by the loop */
  @volatile var asked: M = first
  private var now = first
  private var next: M | Null = null
  private var blocks = 0
  private val ofNext = Array.fill(outputs)(new Array[Float](SoundBlock.frames))

  def render(block: SoundBlock): Unit = {
    val newest = asked
    if (next == null && (newest ne now)) {
      newest.goOnFrom(now)
      next = newest
      blocks = 0
    }
    now.render(block.from, block.to, block.pascals)
    val coming = next
    if (coming == null) return

    for (samples <- ofNext) java.util.Arrays.fill(samples, 0f)
    coming.render(block.from, block.to, ofNext)
    blocks += 1
    if (blocks > MachineChange.unheard) fade(block)
    if (blocks == MachineChange.unheard + MachineChange.fading) {
      now = coming
      next = null
    }
  }

  private def fade(block: SoundBlock): Unit = {
    val from = (blocks - MachineChange.unheard - 1).toFloat / MachineChange.fading
    var k = 0
    while (k < ofNext.length) {
      val (out, in) = (block.pascals(k), ofNext(k))
      var i = 0
      while (i < SoundBlock.frames) {
        val share = from + (i + 1).toFloat / (SoundBlock.frames * MachineChange.fading)
        out(i) += (in(i) - out(i)) * share
        i += 1
      }
      k += 1
    }
  }
}


private[voices] object MachineChange {
  /** blocks */
  inline val unheard = 4
  inline val fading = 4
}
