package me.kright.prostor.sound

import me.kright.prostor.sound.mixing.PlayingVoice

/** A sound that is computed: an engine, the wind. Its fields are the loop's, set at any time; the numbers of [[write]] are all that [[render]] gets of them.
 *
 * @param controls numbers in a row
 * @param outputs  sounds that are computed at once and stand apart, as an exhaust and an intake; a [[SoundSource]] has one of them */
abstract class SoundVoice(val controls: Int, val outputs: Int = 1) {
  require(controls >= 0 && outputs >= 1, s"a voice has no fewer than 0 controls and 1 output, not $controls and $outputs")

  /** once a frame while it is heard, on the loop; what it throws comes out of [[SoundWorld.next]]
   *
   * @param row to be filled, `controls` long */
  def write(row: Array[Double]): Unit

  /** On the thread of the mixer, so it allocates nothing, waits for nothing and touches nothing that [[write]] touches. When it is heard after a silence it goes on with the state it had. */
  def render(block: SoundBlock): Unit

  /** what it has thrown last, in words */
  @volatile private[sound] var fault: String | Null = null
  /** and it has not sounded since */
  @volatile private[sound] var isFailing = false
  private[sound] var playing: PlayingVoice | Null = null

  private[sound] def isClip: Boolean = false

  /** samples */
  private[sound] def length: Long = Long.MaxValue

  private[sound] def skipTo(sample: Long): Unit = ()
}
