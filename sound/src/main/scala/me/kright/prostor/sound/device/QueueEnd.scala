package me.kright.prostor.sound.device

import me.kright.prostor.sound.SoundBlock
import me.kright.prostor.sound.mixing.Limiter

/** What is heard where the queue before a card runs dry: no step, but a block that falls to silence and one that rises from it. Blocks are left, right, left, right, … */
private[sound] object QueueEnd {
  private val fall = Array.tabulate(SoundBlock.frames)(i => (0.5 + 0.5 * Math.cos(Math.PI * (i + 1) / SoundBlock.frames)).toFloat)

  /** `block` goes on beyond its end: turned by half a turn about its last sample, so neither the wave nor its slope steps, and falling */
  def after(block: Array[Float], out: Array[Float]): Unit = {
    var i = 0
    while (i < block.length) {
      val ear = i & 1
      val before = Math.max(0, block.length - 4 - i + 2 * ear)
      val now = (2 * block(block.length - 2 + ear) - block(before)) * fall(i >> 1)
      out(i) = Math.max(-Limiter.ceiling, Math.min(Limiter.ceiling, now))
      i += 1
    }
  }

  /** `block` after silence */
  def rising(block: Array[Float], out: Array[Float]): Unit = {
    var i = 0
    while (i < block.length) {
      out(i) = block(i) * (1 - fall(i >> 1))
      i += 1
    }
  }
}
