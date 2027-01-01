package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.SoundBlock

/** The mixer's side of a bus. */
private[sound] final class BusTrack {
  private[mixing] val left: Array[Float] = new Array[Float](SoundBlock.frames)
  private[mixing] val right: Array[Float] = new Array[Float](SoundBlock.frames)
  private val chain: EffectChain = new EffectChain
  /** 0 while no bus has this place */
  private[mixing] var run = 0
  /** the index of the bus it goes into */
  private[mixing] var parent = 0
  /** and of the one it went into, until `share` is 1; else -1 */
  private[mixing] var before = -1
  /** of `parent`, the rest is that of `before` */
  private[mixing] var share = 1.0
  /** somebody has added to it since the last block */
  private[mixing] var isTouched = false
  private[mixing] var gain = 1.0
  private var isNew = true
  /** blocks */
  private var quiet = BusTrack.tail

  /** the highest of late, and the mean square of the last half second: a tone that fills the output has 1 and 0.5 */
  @volatile var peak = 0f
  @volatile var power = 0f

  def fault: String | Null = chain.fault

  private[mixing] def begin(run: Int, parent: Int): Unit = {
    this.run = run
    this.parent = parent
    before = -1
    share = 1
    chain.clear()
    chain.fault = null
    gain = 1
    isNew = true
    quiet = BusTrack.tail
    peak = 0
    power = 0
  }

  /** what goes into it comes out as it is, and in one place */
  private[mixing] def isPlain: Boolean = chain.isEmpty && gain == 1 && before < 0

  /** its effects and its volume; then it is empty for the next block
   *
   * @param number of the block
   * @return whether there is anything to hear */
  private[mixing] def finish(table: SoundTable, index: Int, number: Long): Boolean = {
    quiet = if (isTouched) 0 else quiet + 1
    isTouched = false
    chain.follow(table.busEffects(index))
    val told = table.busGains(index)
    val from = if (isNew) told else gain
    isNew = false
    gain = if (Math.abs(told - from) < 1e-3) told else from + (told - from) * BusTrack.glide
    if (quiet > BusTrack.tail) {
      peak = 0
      power = 0
      if (table.isBusClosed(index)) {
        chain.clear()
        gain = 1
      } else chain.settle()
      return false
    }

    if (!Samples.areFinite(left) || !Samples.areFinite(right)) clear()
    if (!chain.isEmpty) chain.process(left, right, number)
    if (from != 1 || gain != 1) {
      Samples.multiply(left, from, gain)
      Samples.multiply(right, from, gain)
    }
    measure()
    true
  }

  private[mixing] def addTo(parent: BusTrack): Unit = {
    var i = 0
    while (i < left.length) {
      parent.left(i) += left(i)
      parent.right(i) += right(i)
      i += 1
    }
    parent.isTouched = true
  }

  private[mixing] def addTo(parent: BusTrack, from: Double, until: Double): Unit = {
    Samples.addTo(parent.left, left, from, until)
    Samples.addTo(parent.right, right, from, until)
    parent.isTouched = true
  }

  private[mixing] def clear(): Unit = {
    java.util.Arrays.fill(left, 0f)
    java.util.Arrays.fill(right, 0f)
  }

  private def measure(): Unit = {
    peak = Math.max(peak * BusTrack.kept, Math.max(Samples.peak(left), Samples.peak(right)))
    var sum = 0f
    var i = 0
    while (i < left.length) {
      sum += left(i) * left(i) + right(i) * right(i)
      i += 1
    }
    power = power * BusTrack.kept + sum / (2 * left.length) * (1 - BusTrack.kept)
  }
}


private[sound] object BusTrack {
  /** a second and a half, in which effects may ring */
  inline val tail = 280
  /** of a change of its volume in a block */
  private inline val glide = 0.3
  /** of a meter a block: a third is left after half a second */
  private inline val kept = 0.9894f
}
