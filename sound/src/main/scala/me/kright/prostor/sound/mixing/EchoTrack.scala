package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.{SoundBlock, SoundSpace, SpaceListener}

/** The mixer's side of what a space answers: the bus it goes onto, and a crossfade from the one before. */
private[mixing] final class EchoTrack(buses: BusTracks) {
  /** -1 before the first block */
  private var bus = -1
  private var before = -1
  /** of `bus`, the rest is that of `before` */
  private var share = 1.0
  /** only while it changes */
  private val left, right = new Array[Float](SoundBlock.frames)

  /** what went onto a bus that has become plain and is gone goes on into its parent */
  def pass(gone: Int, parent: Int): Unit = {
    if (bus == gone) bus = parent
    if (before == gone) before = parent
  }

  /** @param told the index of a bus; while one comes in, another waits */
  def answer(space: SoundSpace, listener: SpaceListener, told: Int): Unit = {
    if (bus < 0) bus = told
    if (share == 1 && told != bus) {
      before = bus
      bus = told
      share = 0
    }
    if (share == 1) {
      val to = buses(bus)
      listener.left = to.left
      listener.right = to.right
      // one that throws may have added something
      var isHeard = true
      try isHeard = space.answer(listener) finally if (isHeard) to.isTouched = true
    } else {
      java.util.Arrays.fill(left, 0f)
      java.util.Arrays.fill(right, 0f)
      listener.left = left
      listener.right = right
      val from = share
      share = Math.min(1.0, share + 1.0 / SoundPath.fadeBlocks)
      if (space.answer(listener)) {
        add(buses(before), 1 - from, 1 - share)
        add(buses(bus), from, share)
      }
    }
  }

  private def add(to: BusTrack, from: Double, until: Double): Unit = {
    Samples.addTo(to.left, left, from, until)
    Samples.addTo(to.right, right, from, until)
    to.isTouched = true
  }
}
