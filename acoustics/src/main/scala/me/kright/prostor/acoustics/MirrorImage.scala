package me.kright.prostor.acoustics

import me.kright.prostor.sound.mixing.{Samples, SincReader}
import me.kright.prostor.sound.{SoundBlock, SpaceBlock}

/** An image that is heard: of which place, behind which plane, and how what the place has sent is read. The mixer's. */
private[acoustics] final class MirrorImage(way: Int) {
  /** for the head */
  val block: SpaceBlock = new SpaceBlock
  block.way = way
  /** -1 while it is free */
  var place = -1
  /** the plane, its normal towards who listens */
  var normalX, normalY, normalZ, distance = 0.0
  /** what is mirrored in each band now, without the way, and what is open of that as it was looked at last */
  val mirrored, open: Array[Double] = new Array[Double](3)
  /** it goes on as it went, and fades */
  var isLeaving = false
  /** something of it is in this block */
  var isHeard = false
  /** from the listener to it, one long, in the world */
  var toX, toY, toZ = 0.0

  /** 0 to 1 */
  private var share = 0.0
  /** `open`, followed softly */
  private val passing = new GlidingNumbers(3, MirrorImage.following)
  private val bands = new BandGains
  private val read = new Array[Float](SoundBlock.frames)
  private var metres = 0.0
  /** samples behind what the place sends, and by how many more in the last block */
  private var delay, step = 0.0
  private var isNew = false
  /** blocks of silence that the head still gets */
  private var ringing = 0

  def isFree: Boolean = place < 0

  /** @param isLoud from its first block on: then it rises, for no wall has come from the side */
  def begin(place: Int, isLoud: Boolean): Unit = {
    this.place = place
    share = if (isLoud) 0 else 1
    isLeaving = false
    isNew = true
    block.isFirst = true
    bands.clear()
    passing.forget()
    ringing = 0
  }

  def listen(history: PlaceHistory, listenerX: Double, listenerY: Double, listenerZ: Double): Unit = {
    val before = if (isLeaving) delay else {
      val last = delay
      findPlace(history, listenerX, listenerY, listenerZ)
      last
    }
    if (isNew) step = 0
    else if (isLeaving) delay = Math.clamp(delay + step, PlaceHistory.least, MirrorImage.longest)
    else {
      // the planes of a wall that bends take turns, which shall not be a step
      delay = Math.clamp(delay, before - MirrorImage.mostStep, before + MirrorImage.mostStep)
      step = delay - before
    }
    val from = share
    share = if (isLeaving) Math.max(0.0, share - Echoes.fadeStep) else Math.min(1.0, share + Echoes.fadeStep)

    java.util.Arrays.fill(block.samples, 0f)
    if (from == 0 && share == 0) bands.clear()
    val gain = MirrorImages.shareOf(metres) / Math.max(metres, 1.0)
    val further = delay * MirrorImages.metresOfSample
    if (mirrored(0) > 0) passing.follow(open)
    val low = gain * mirrored(0) * passing.now(0) * MirrorImage.left(0, further)
    val middle = gain * mirrored(1) * passing.now(1) * MirrorImage.left(1, further)
    val high = gain * mirrored(2) * passing.now(2) * MirrorImage.left(2, further)
    if ((from > 0 || share > 0) && (bands.isOpen || low > 0 || middle > 0 || high > 0)) {
      val start = if (isNew) delay else before
      SincReader.read(history.ring, (history.written - SoundBlock.frames).toDouble - start, 1 - (delay - start) / SoundBlock.frames, read)
      bands.addTo(block.samples, read, low, middle, high)
      if (from < 1 || share < 1) Samples.multiply(block.samples, from, share)
      ringing = SpaceBlock.ringBlocks
      isHeard = true
    } else {
      bands.clear()
      isHeard = ringing > 0
      ringing -= 1
      if (!isHeard) place = -1
    }
    isNew = false
  }

  /** Where the image is whose sound arrives now, and how late: what is read has been sent from where the place was then. */
  private def findPlace(history: PlaceHistory, listenerX: Double, listenerY: Double, listenerZ: Double): Unit = {
    var i = if (isNew) 6 else 3
    if (isNew) delay = 0
    while (i > 0) {
      history.look(delay)
      val twice = 2 * (normalX * history.x + normalY * history.y + normalZ * history.z - distance)
      toX = history.x - twice * normalX - listenerX
      toY = history.y - twice * normalY - listenerY
      toZ = history.z - twice * normalZ - listenerZ
      metres = Math.sqrt(toX * toX + toY * toY + toZ * toZ)
      delay = Math.clamp((metres - history.metres) / MirrorImages.metresOfSample, PlaceHistory.least, MirrorImage.longest)
      i -= 1
    }
    val one = 1 / Math.max(metres, 1e-6)
    toX *= one
    toY *= one
    toZ *= one
  }
}


private[acoustics] object MirrorImage {
  /** samples */
  private inline val longest = 7000.0
  /** samples a block: what comes nearer by 200 m/s */
  private inline val mostStep = 0.6 * SoundBlock.frames
  /** of the way that is left, a block: 30 ms to a third */
  private val following = 1 - Math.exp(-SoundBlock.seconds / 0.03)
  /** what a metre of air takes of the pressure in each band, as from the echoes */
  private val losses = PhononSimulator.airRates.map(_ / (2 * PhononSimulator.speed))

  /** of the pressure, after some metres */
  private def left(band: Int, metres: Double): Double = Math.exp(-losses(band) * metres)
}
