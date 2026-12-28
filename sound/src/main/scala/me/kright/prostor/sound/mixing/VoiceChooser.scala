package me.kright.prostor.sound.mixing

/** The strongest few of many voices, in one pass. */
private[mixing] final class VoiceChooser {
  /** the weakest is the first: a heap */
  private val chosen = new Array[PlayingVoice | Null](VoiceChooser.most)
  private val powers = new Array[Double](VoiceChooser.most)
  private var size = 0
  private var limit = 0

  def begin(most: Int): Unit = {
    size = 0
    limit = most
  }

  def offer(voice: PlayingVoice, power: Double): Unit = {
    if (size < limit) {
      size += 1
      up(voice, power)
    } else if (power > powers(0)) down(voice, power)
  }

  def count: Int = size

  /** takes the weakest away */
  def takeWeakest(): PlayingVoice = {
    val weakest = chosen(0).nn
    size -= 1
    if (size > 0) down(chosen(size).nn, powers(size))
    weakest
  }

  private def up(voice: PlayingVoice, power: Double): Unit = {
    var at = size - 1
    while (at > 0 && powers((at - 1) / 2) > power) {
      put(at, chosen((at - 1) / 2).nn, powers((at - 1) / 2))
      at = (at - 1) / 2
    }
    put(at, voice, power)
  }

  private def down(voice: PlayingVoice, power: Double): Unit = {
    var at = 0
    var isFound = false
    while (!isFound) {
      val left = 2 * at + 1
      val weaker = if (left + 1 < size && powers(left + 1) < powers(left)) left + 1 else left
      if (weaker < size && powers(weaker) < power) {
        put(at, chosen(weaker).nn, powers(weaker))
        at = weaker
      } else isFound = true
    }
    put(at, voice, power)
  }

  private def put(at: Int, voice: PlayingVoice, power: Double): Unit = {
    chosen(at) = voice
    powers(at) = power
  }
}


private[mixing] object VoiceChooser {
  inline val most = 48
}
