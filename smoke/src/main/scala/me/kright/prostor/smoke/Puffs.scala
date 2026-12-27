package me.kright.prostor.smoke

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.flatarray.FlatMutableView.*
import me.kright.gametools.flatarray.FlatView.*

/** The puffs of one source, the oldest first: neighbours here are neighbours on its trail. */
private[smoke] final class Puffs {
  var all: FlatArray[Puff] = FlatArray[Puff](64)
  var size = 0

  inline def add(inline puff: Puff): Unit = {
    if (size == all.size) grow()
    all(size) = puff
    size += 1
  }

  def clear(): Unit = size = 0

  def grow(): Unit = {
    val larger = FlatArray[Puff](2 * all.size)
    System.arraycopy(all.array, 0, larger.array, 0, all.array.length)
    all = larger
  }
}
