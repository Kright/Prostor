package me.kright.prostor.sound

/** A clip as it is heard a metre away. */
private[sound] final class ClipVoice(clip: SoundClip, levelDb: Double, isLooped: Boolean) extends SoundVoice(controls = 0) {
  /** for the sum of both channels */
  private val scale = (if (clip.loudness > 0) SoundLevel.pascals(levelDb) / clip.loudness / 2 else 0.0).toFloat
  private var next = 0L

  def write(row: Array[Double]): Unit = ()

  def render(block: SoundBlock): Unit = {
    val out = block.pascals(0)
    var done = 0
    while (done < out.length && (isLooped || next < clip.left.length)) {
      val at = (next % clip.left.length).toInt
      val count = Math.min(out.length - done, clip.left.length - at)
      var i = 0
      while (i < count) {
        out(done + i) = (clip.left(at + i) + clip.right(at + i)) * scale
        i += 1
      }
      done += count
      next += count
    }
  }

  override private[sound] def isClip: Boolean = true

  override private[sound] def length: Long = if (isLooped) Long.MaxValue else clip.left.length

  override private[sound] def skipTo(sample: Long): Unit = next = sample
}
