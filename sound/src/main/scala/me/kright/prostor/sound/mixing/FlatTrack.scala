package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.{FlatSound, SoundBlock, SoundClip}

/** The mixer's side of a sound without a place. */
private[mixing] final class FlatTrack(slot: Int) {
  private var run = 0
  private var isHeard = false
  private var next = 0L
  /** 0 to 1, of a fade */
  private var share = 0.0
  private var gain = 0.0
  private var isStarting = false
  private val left = new Array[Float](SoundBlock.frames)
  private val right = new Array[Float](SoundBlock.frames)

  /** @return whether the thread that decodes was late */
  def mix(table: SoundTable, tables: SoundTables, buses: Array[BusTrack]): Boolean = {
    val told = table.flatRuns(slot)
    if (told != 0 && told != run) {
      run = told
      isHeard = true
      isStarting = true
      next = table.flatAges(slot)
      share = if (next == 0) 1 else 0
    }
    if (!isHeard) return false

    val sound = table.flats(slot).nn
    val isLeaving = table.isFlatLeaving(slot)
    val clip = sound.clip
    val stream = sound.stream
    val count = if (clip != null) take(clip, sound.isLooped) else stream.nn.take(left, right)
    java.util.Arrays.fill(left, count, left.length, 0f)
    java.util.Arrays.fill(right, count, right.length, 0f)

    if (isStarting) gain = table.flatGains(slot) * share
    isStarting = false
    share = if (isLeaving) Math.max(0.0, share - 1.0 / SoundPath.fadeBlocks) else Math.min(1.0, share + 1.0 / SoundPath.fadeBlocks)
    val end = table.flatGains(slot) * share
    val bus = buses(sound.bus.index)
    Samples.addTo(bus.left, left, gain, end)
    Samples.addTo(bus.right, right, gain, end)
    bus.isTouched = true
    gain = end

    val isOver = if (clip != null) !sound.isLooped && next >= clip.left.length else stream.nn.hasEnded
    if (isOver || (isLeaving && share == 0)) {
      isHeard = false
      tables.flatsDone.set(slot, run)
    }
    stream != null && count < left.length && !isOver
  }

  private def take(clip: SoundClip, isLooped: Boolean): Int = {
    val length = clip.left.length
    var done = 0
    while (done < left.length && (isLooped || next < length)) {
      val at = (next % length).toInt
      val count = Math.min(left.length - done, length - at)
      System.arraycopy(clip.left, at, left, done, count)
      System.arraycopy(clip.right, at, right, done, count)
      done += count
      next += count
    }
    done
  }
}
