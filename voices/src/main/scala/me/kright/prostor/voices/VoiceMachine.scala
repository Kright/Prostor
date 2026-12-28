package me.kright.prostor.voices

/** What computes a voice by one value that never changes. It is made on the loop, and then belongs to the thread of the mixer. */
private[voices] trait VoiceMachine[M] {
  /** adds nothing: `pascals` are zeros and are filled, by output; the controls are those of a [[me.kright.prostor.sound.SoundBlock]] */
  def render(from: Array[Double], to: Array[Double], pascals: Array[Array[Float]]): Unit

  /** before its first block: it turns on from where the other one stands */
  def goOnFrom(before: M): Unit
}
