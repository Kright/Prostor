package me.kright.prostor.scene.gpu

import me.kright.gametools.mathutil.{Bisection, FastRange}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.VulkanDevice

/** Hands out ranges of the numbers below `limit`: the shortest hole that is long enough, the lowest of such, else the numbers after all that were given. One number is
 * the lowest that is free. Any thread. */
final class RangePool(val label: String, val limit: Int) {
  /** The holes from the highest to the lowest, for most is done at the lowest. Between two of them something is taken, and between the
   * highest and [[end]] too. */
  private var firsts = new Array[Int](16)
  private var ends = new Array[Int](16)
  private var holes = 0
  private var takenEnd = 0
  private var freeInHoles = 0
  private var leaving = 0

  /** nothing is taken from here on: so long are the buffers behind the pool */
  def end: Int = synchronized(takenEnd)

  /** with what is [[returning]] */
  def taken: Int = synchronized(takenEnd - freeInHoles)

  /** of what is taken, what nobody needs any more but lists that are not done */
  def returning: Int = synchronized(leaving)

  /** the largest count that [[take]] has room for now */
  def longest: Int = synchronized {
    var most = limit - takenEnd
    for (i <- FastRange(holes)) most = Math.max(most, ends(i) - firsts(i))
    most
  }

  def holeCount: Int = synchronized(holes)

  /** @return the first of `count` numbers in a row */
  def take(count: Int): Int = synchronized {
    require(count > 0, s"$label: a range of $count")

    val hole = holeFor(count)
    if (hole < 0) takeAtEnd(count)
    else {
      val first = firsts(hole)
      firsts(hole) += count
      if (firsts(hole) == ends(hole)) removeHole(hole)
      freeInHoles -= count
      first
    }
  }

  /** [[take]] for what uploads fill: when `scope` closes, the numbers come back after the lists that may read there */
  def take(count: Int, scope: CloseableScope)(using device: VulkanDevice): Int = {
    val first = take(count)
    scope.onClose {
      leave(count)
      device.lifetimes.closeLater(() => giveLeft(first, count))
    }
    first
  }

  /** so many numbers of a range are [[returning]], until [[giveLeft]] */
  private[scene] def leave(count: Int): Unit = synchronized(leaving += count)

  private[scene] def giveLeft(first: Int, count: Int): Unit = synchronized {
    leaving -= count
    give(first, count)
  }

  /** all of a range that was taken, or a part of it */
  def give(first: Int, count: Int): Unit = synchronized {
    val rangeEnd = first + count
    val below = holeBelow(first)
    val above = below - 1
    val isTaken = first >= 0 && count > 0 && count <= takenEnd - first &&
      (below == holes || ends(below) <= first) && (above < 0 || rangeEnd <= firsts(above))
    if (!isTaken) throw new IllegalArgumentException(s"$label: $count numbers from $first are given back and are not taken")

    val joinsBelow = below < holes && ends(below) == first
    if (rangeEnd == takenEnd) {
      takenEnd = if (joinsBelow) firsts(below) else first
      if (joinsBelow) {
        freeInHoles -= first - firsts(below)
        removeHole(below)
      }
    } else {
      val joinsAbove = above >= 0 && firsts(above) == rangeEnd
      if (joinsBelow && joinsAbove) {
        firsts(above) = firsts(below)
        removeHole(below)
      }
      else if (joinsBelow) ends(below) = rangeEnd
      else if (joinsAbove) firsts(above) = first
      else insertHole(below, first, rangeEnd)
      freeInHoles += count
    }
  }

  private def holeFor(count: Int): Int = {
    if (count == 1) return holes - 1
    var found = -1
    var least = Int.MaxValue
    var hole = holes - 1
    while (hole >= 0 && least > count) {
      val length = ends(hole) - firsts(hole)
      if (length >= count && length < least) {
        found = hole
        least = length
      }
      hole -= 1
    }
    found
  }

  private def takeAtEnd(count: Int): Int = {
    if (count > limit - takenEnd) {
      throw new IllegalStateException(
        s"$label: no room for $count in a row, ${takenEnd - freeInHoles} of $limit are taken, ${limit - takenEnd} are free at the end, the rest in $holes holes")
    }
    val first = takenEnd
    takenEnd += count
    first
  }

  /** the highest hole that begins below `number` or at it; [[holes]] if there is none */
  private def holeBelow(number: Int): Int = Bisection.searchIndex(-1, holes)(firsts(_) > number) + 1

  private def insertHole(index: Int, first: Int, rangeEnd: Int): Unit = {
    if (holes == firsts.length) {
      firsts = java.util.Arrays.copyOf(firsts, holes * 2).nn
      ends = java.util.Arrays.copyOf(ends, holes * 2).nn
    }
    System.arraycopy(firsts, index, firsts, index + 1, holes - index)
    System.arraycopy(ends, index, ends, index + 1, holes - index)
    firsts(index) = first
    ends(index) = rangeEnd
    holes += 1
  }

  private def removeHole(index: Int): Unit = {
    holes -= 1
    System.arraycopy(firsts, index + 1, firsts, index, holes - index)
    System.arraycopy(ends, index + 1, ends, index, holes - index)
  }
}
