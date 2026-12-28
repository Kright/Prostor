package me.kright.prostor.sound

import me.kright.prostor.sound.mixing.Samples

/** Louder on the side it comes from, the same power from everywhere, 11 dB between the ears at most. It knows no ahead and behind. */
object TwoSpeakers extends SoundSpace {
  private inline val width = 0.85

  def hear(heard: SpaceBlock): Unit = {
    val from = width * heard.fromX * (1 - heard.fromAround)
    val to = width * heard.toX * (1 - heard.toAround)
    Samples.addTo(heard.left, heard.samples, Math.sqrt((1 + from) / 2), Math.sqrt((1 + to) / 2))
    Samples.addTo(heard.right, heard.samples, Math.sqrt((1 - from) / 2), Math.sqrt((1 - to) / 2))
  }
}
