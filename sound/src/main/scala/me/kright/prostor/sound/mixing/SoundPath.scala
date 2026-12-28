package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.{Directivity, SoundBlock, SoundSource, SoundSpace, SpaceBlock, SpaceListener}

/** One way of a sound from its ring to the ears. A sound has two: when it jumps the one it was heard by fades while the other rises.
 *
 * @param way as a [[SoundSpace]] knows it */
private[mixing] final class SoundPath(way: Int, listener: SpaceListener) {
  private val heard = new SpaceBlock(listener)
  heard.way = way
  private val air = new StateFilter
  private val side = new SideFilter
  /** of `side`, for walls */
  private val around = new Array[Float](SoundBlock.frames)
  private var warped = 0.0
  /** samples since the ring began: what was read last, and how far a sample went on */
  private var at = 0.0
  private var step = 1.0
  /** without `share` */
  private var gain = 0.0
  /** the gain as the last block ended, with everything */
  private var last = 0.0
  /** 0 to 1: rises and falls in [[SoundPath.fadeBlocks]] */
  private var share = 0.0
  private var isRising = false
  /** blocks of silence that the space still gets */
  private var ringing = 0
  /** who remembers something of this way */
  private var heardBy: SoundSpace | Null = null
  /** it has made no block yet */
  private var isNew = false

  def isSilent: Boolean = !isRising && share == 0 && ringing == 0

  def leave(): Unit = isRising = false

  /** without a fade */
  def silence(): Unit = {
    isRising = false
    share = 0
    last = 0
    ringing = 0
  }

  /** @param at     where the block before would have ended
   * @param isFull heard at once, for a sound that begins itself */
  def begin(at: Double, isFull: Boolean): Unit = {
    this.at = at
    isRising = true
    share = if (isFull) 1 else 0
    last = 0
    air.reset()
    heard.isFirst = true
    isNew = true
  }

  /** whether the block may end there without a tone that nobody knows; if not, the sound has jumped */
  def reaches(end: Double): Boolean = {
    val step = (end - at) / SoundBlock.frames
    step > SoundPath.slowest && step < SoundPath.fastest
  }

  def moveTo(end: Double, gain: Double, warped: Double): Unit = {
    step = (end - at) / SoundBlock.frames
    this.gain = gain
    this.warped = warped
  }

  def lookAway(directivity: Directivity, behind: Double): Unit = side.aim(directivity, behind)

  /** a direction in the axes of the head, one long */
  def comeFrom(x: Double, y: Double, z: Double, metres: Double, around: Double): Unit = {
    heard.toX = x
    heard.toY = y
    heard.toZ = z
    heard.metres = metres
    heard.toAround = around
  }

  /** where that is in the world */
  def standAt(source: SoundSource, x: Double, y: Double, z: Double, radius: Double, isCarried: Boolean, echoGain: Double): Unit = {
    heard.source = source
    heard.x = x
    heard.y = y
    heard.z = z
    heard.radius = radius
    heard.isCarried = isCarried
    heard.echoGain = echoGain
  }

  /** @param from what all that has a place was multiplied with as the last block ended
   * @param to   and what as this one ends */
  def mix(ring: DelayRing, from: Double, to: Double, space: SoundSpace, bus: BusTrack, busGain: Double): Unit = {
    if (heard.isFirst) {
      heard.fromX = heard.toX
      heard.fromY = heard.toY
      heard.fromZ = heard.toZ
      heard.fromAround = heard.toAround
    }
    // a sound that begins itself has its loudness at once
    if (isNew && share == 1) last = gain * from
    if (isNew) side.reset()
    isNew = false
    share = if (isRising) Math.min(1.0, share + 1.0 / SoundPath.fadeBlocks) else Math.max(0.0, share - 1.0 / SoundPath.fadeBlocks)
    val end = gain * share * to
    if (last != 0 || end != 0) {
      SincReader.read(ring, at, step, heard.samples)
      air.lowPass(warped)
      air.process(heard.samples)
      Samples.multiply(heard.samples, last, end)
      if (side.isOpen) heard.around = heard.samples else {
        side.process(heard.samples, around)
        heard.around = around
      }
      ringing = SpaceBlock.ringBlocks
      give(space, bus, busGain)
    } else if (ringing > 0) {
      java.util.Arrays.fill(heard.samples, 0f)
      heard.around = heard.samples
      ringing -= 1
      give(space, bus, busGain)
    }
    at += step * SoundBlock.frames
    last = end
    heard.fromX = heard.toX
    heard.fromY = heard.toY
    heard.fromZ = heard.toZ
    heard.fromAround = heard.toAround
  }

  private def give(space: SoundSpace, bus: BusTrack, busGain: Double): Unit = {
    if (space ne heardBy) {
      heard.isFirst = true
      val source = heard.source
      if (source != null) {
        source.passing = 1
        source.behind = null
      }
    }
    heardBy = space
    heard.left = bus.left
    heard.right = bus.right
    heard.busGain = busGain
    space.hear(heard)
    heard.isFirst = false
  }
}


private[sound] object SoundPath {
  /** 21 ms */
  inline val fadeBlocks = 4
  /** half of what a sound may do that goes away as fast as itself, and two octaves up */
  private inline val slowest = 0.25
  private inline val fastest = 4.0
}
