package me.kright.prostor.sound

/** A sound without a place, as it lies in its file: music, a click of a menu. [[SoundWorld.playFlat]] makes it. */
final class FlatSound private[sound](private[sound] val clip: SoundClip | Null, private[sound] val stream: SoundStream | Null, val bus: SoundBus, var gain: Double, val isLooped: Boolean) {
  @volatile private var isOver = false
  private[sound] var isStopped = false
  private[sound] var slot = -1
  /** samples it has sounded: told by the mixer while it has a slot, else by the loop */
  @volatile private[sound] var age = 0.0

  /** It fades in 20 ms and stands where it is, until it is let go on and rises from there. */
  var isHeld: Boolean = false

  /** How much of it has been mixed: of what is looped since its beginning came round last. From any thread. */
  def heardSeconds: Double = {
    val heard = age
    val round = if (!isLooped) 0.0 else if (clip != null) clip.left.length.toDouble else stream.nn.round
    (if (round > 0) heard % round else heard) / SoundBlock.rate
  }

  /** it fades in 20 ms */
  def stop(): Unit = isStopped = true

  /** from any thread */
  def hasEnded: Boolean = isOver

  private[sound] def end(): Unit = isOver = true
}
