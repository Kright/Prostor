package me.kright.prostor.sound

/** A sound without a place, as it lies in its file: music, a click of a menu. [[SoundWorld.playFlat]] makes it. */
final class FlatSound private[sound](private[sound] val clip: SoundClip | Null, private[sound] val stream: SoundStream | Null, val bus: SoundBus, var gain: Double, val isLooped: Boolean) {
  @volatile private var isOver = false
  private[sound] var isStopped = false
  private[sound] var slot = -1
  /** samples since it was added */
  private[sound] var age = 0.0

  /** it fades in 20 ms */
  def stop(): Unit = isStopped = true

  /** from any thread */
  def hasEnded: Boolean = isOver

  private[sound] def end(): Unit = isOver = true
}
