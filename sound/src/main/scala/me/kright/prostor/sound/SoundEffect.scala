package me.kright.prostor.sound

/** What changes all of a [[SoundBus]]. An instance stands on one bus, for it remembers what it has heard. */
trait SoundEffect {
  /** On the thread of the mixer, so it allocates nothing and waits for nothing: `SoundBlock.frames` samples of each ear, changed in place. A sound that fills the output goes from -1 to 1. */
  def process(left: Array[Float], right: Array[Float]): Unit
}
