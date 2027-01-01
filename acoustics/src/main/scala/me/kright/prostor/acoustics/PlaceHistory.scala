package me.kright.prostor.acoustics

import me.kright.prostor.sound.SoundBlock
import me.kright.prostor.sound.mixing.{DelayRing, SincReader}

/** What a place that echoes has sent in the last 0.17 s, and where it was: images are read out of it. The mixer's. */
private[acoustics] final class PlaceHistory {
  val ring: DelayRing = new DelayRing(PlaceHistory.blocks * SoundBlock.frames)
  /** samples since it began */
  var written = 0L
  /** what [[look]] has found: metres in the world, and those from there to the listener that its sound had behind it already */
  var x, y, z, metres = 0.0

  /** four numbers as each block ended */
  private val places = new Array[Double](4 * PlaceHistory.blocks)
  /** blocks since it was anywhere */
  private var known = 0
  /** [[EchoPlace.needed]] of who has the place: another one for each */
  private var owner = 0L

  /** @return false if the place, or who hears it, has jumped, or it is another's now: images of it do not go on */
  def write(place: EchoPlace): Boolean = {
    val isNew = place.needed != owner
    if (isNew) {
      owner = place.needed
      ring.clear()
      known = 0
    }
    ring.write(place.input, written, 1, 1)
    written += SoundBlock.frames
    val at = index(0)
    places(at) = place.x
    places(at + 1) = place.y
    places(at + 2) = place.z
    places(at + 3) = place.metres
    val hasJumped = known > 0 && isFar(at, index(1))
    if (hasJumped) known = 0
    known = Math.min(known + 1, PlaceHistory.blocks)
    // before that it is taken to have come along a line, for a car that a sound begins in drives already
    if (known <= 2) fillBefore(at)
    !hasJumped && !isNew
  }

  private def fillBefore(at: Int): Unit = {
    var i = 0
    while (i < 4) {
      val step = if (known == 2) places(index(1) + i) - places(at + i) else 0.0
      var back = known
      while (back < PlaceHistory.blocks) {
        places(index(back) + i) = places(at + i) + step * back
        back += 1
      }
      i += 1
    }
  }

  /** @param back samples before the end of the last block */
  def look(back: Double): Unit = {
    val blocks = Math.clamp(back / SoundBlock.frames, 0.0, PlaceHistory.blocks - 1.001)
    val whole = blocks.toInt
    val share = blocks - whole
    val (from, to) = (index(whole), index(whole + 1))
    x = places(from) + (places(to) - places(from)) * share
    y = places(from + 1) + (places(to + 1) - places(from + 1)) * share
    z = places(from + 2) + (places(to + 2) - places(from + 2)) * share
    metres = places(from + 3) + (places(to + 3) - places(from + 3)) * share
  }

  private def index(back: Int): Int = ((written / SoundBlock.frames - 1 - back) & (PlaceHistory.blocks - 1)).toInt * 4

  private def isFar(at: Int, before: Int): Boolean = {
    val (alongX, alongY, alongZ) = (places(at) - places(before), places(at + 1) - places(before + 1), places(at + 2) - places(before + 2))
    val further = places(at + 3) - places(before + 3)
    Math.max(alongX * alongX + alongY * alongY + alongZ * alongZ, further * further) > PlaceHistory.farthest * PlaceHistory.farthest
  }
}


private[acoustics] object PlaceHistory {
  /** a power of two; 58 m of a way */
  private inline val blocks = 32
  /** metres in a block: 190 m/s */
  private inline val farthest = 1.0
  /** samples: nothing nearer is there to be read between */
  inline val least = SincReader.ahead
}
