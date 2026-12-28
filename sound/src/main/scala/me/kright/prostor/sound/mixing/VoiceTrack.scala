package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.SoundBlock

/** The mixer's side of a voice in a slot: renders its blocks, and first those that are on their way to the ears already. */
private[mixing] final class VoiceTrack(slot: Int) {
  var run = 0
  /** samples in the rings */
  var written = 0L
  /** the ring begins where the voice itself does */
  var isFromStart = false
  private var playing: PlayingVoice | Null = null
  /** blocks that are late */
  private var missing = 0
  private var end = Long.MaxValue
  private var controlsLeft = 0
  private var silentUntil = 0L

  /** its rings have all that is on its way */
  def isWhole: Boolean = missing == 0

  /** @param delay samples to the farthest of its listeners */
  def begin(table: SoundTable, delay: Double): Unit = {
    run = table.voiceRuns(slot)
    val sounding = table.voices(slot).nn
    playing = sounding
    val age = table.voiceAges(slot)
    val past = Math.min(Math.ceil(delay / SoundBlock.frames).toLong + 1, (age + SoundBlock.frames - 1) / SoundBlock.frames)
    val start = Math.max(0L, age - past * SoundBlock.frames)
    missing = past.toInt
    written = 0
    isFromStart = start == 0
    end = if (sounding.voice.length == Long.MaxValue) Long.MaxValue else sounding.voice.length - start
    silentUntil = 0
    sounding.voice.skipTo(start)
    System.arraycopy(table.controls(slot), 0, sounding.block.nn.to, 0, sounding.voice.controls)
    controlsLeft = 0
  }

  /** new controls are there in two blocks */
  def follow(): Unit = controlsLeft = 2

  /** whether all has been heard by who has read so far */
  def isOver(read: Double): Boolean = end != Long.MaxValue && read > end + SincReader.taps

  /** the block of now, and some of those that are late
   *
   * @param number of the block, for a voice that has failed to wait
   * @param atOnce late ones at most
   * @return how many late ones there were */
  def render(table: SoundTable, sources: Array[SourceTrack], number: Long, atOnce: Int): Int = {
    val sounding = playing.nn
    val block = sounding.block.nn
    val late = Math.min(missing, atOnce)
    missing -= late
    var left = late + 1
    while (left > 0) {
      moveControls(block, table.controls(slot))
      var k = 0
      while (k < block.pascals.length) {
        java.util.Arrays.fill(block.pascals(k), 0f)
        k += 1
      }
      if (number >= silentUntil) renderOne(sounding, block, number)
      k = 0
      while (k < sources.length) {
        val source = sources(k)
        if (source.isHeard && source.voice == slot) source.send(block.pascals(source.output), written)
        k += 1
      }
      written += SoundBlock.frames
      left -= 1
    }
    late
  }

  private def moveControls(block: SoundBlock, told: Array[Double]): Unit = {
    var k = 0
    while (k < block.to.length) {
      block.from(k) = block.to(k)
      if (controlsLeft == 1) block.to(k) = told(k) else if (controlsLeft == 2) block.to(k) = (block.to(k) + told(k)) / 2
      k += 1
    }
    if (controlsLeft > 0) controlsLeft -= 1
  }

  private def renderOne(sounding: PlayingVoice, block: SoundBlock, number: Long): Unit = {
    try {
      sounding.voice.render(block)
      var k = 0
      while (k < block.pascals.length) {
        if (!Samples.areFinite(block.pascals(k))) throw new ArithmeticException(s"it has made what is no number, output $k")
        k += 1
      }
      if (sounding.voice.isFailing) sounding.voice.isFailing = false
    } catch { case e: Throwable =>
      sounding.voice.fault = e.toString
      sounding.voice.isFailing = true
      silentUntil = number + SoundMixer.retryBlocks
      for (samples <- block.pascals) java.util.Arrays.fill(samples, 0f)
    }
  }
}
