package me.kright.prostor.sound

import me.kright.prostor.sound.mixing.StateFilter

/** What is above `hertz` is taken away, 12 dB for an octave: a closed car, a wall between, a head under water. It may be changed while it sounds. */
final class LowPass(@volatile var hertz: Double) extends SoundEffect {
  private val left, right = new StateFilter
  private var now = 0.0

  def process(left: Array[Float], right: Array[Float]): Unit = {
    val told = Math.max(10.0, Math.min(hertz, 20_000.0))
    // so slowly that no step of it is heard
    now = if (now == 0) told else now * Math.pow(told / now, 0.2)
    val warped = StateFilter.warped(now)
    this.left.lowPass(warped)
    this.right.lowPass(warped)
    this.left.process(left)
    this.right.process(right)
  }
}
