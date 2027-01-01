package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.{SoundBus, SoundSettings}

import scala.collection.mutable.ArrayBuffer

/** The loop's side of all buses: each has an index from its beginning until the mixer has let it go. */
private[sound] final class SoundBuses {
  /** those that are closed too, until they are gone */
  val living = new ArrayBuffer[SoundBus]
  private var made = 0

  def freeIndex(name: String): Int = {
    require(living.size < SoundBus.most, s"${SoundBus.most} buses at most, and $name is one more: close those that nobody needs, and their places are free some 0.1 s later")
    Iterator.from(0).filterNot(index => living.exists(_.index == index)).next()
  }

  /** @return its run */
  def add(bus: SoundBus): Int = {
    living += bus
    made += 1
    made
  }

  /** @param tables null while nobody mixes */
  def next(tables: SoundTables | Null): Unit = {
    var i = 0
    while (i < living.size) {
      val bus = living(i)
      if (bus.isClosed && (tables == null || tables.busesDone.get(bus.index) == bus.run)) {
        bus.isGone = true
        living.remove(i)
      } else i += 1
    }
  }

  def write(table: SoundTable, settings: SoundSettings): Unit = {
    java.util.Arrays.fill(table.busRuns, 0)
    var i = 0
    while (i < living.size) {
      val bus = living(i)
      val parent = bus.out
      table.busRuns(bus.index) = bus.run
      table.busParents(bus.index) = if (parent == null) 0 else parent.heard.index
      table.busGains(bus.index) = if (bus.isClosed) 1 else Samples.gain(bus.gain) * settings.volume(bus.name)
      table.busEffects(bus.index) = bus.effects
      table.isBusClosed(bus.index) = bus.isClosed
      i += 1
    }
  }
}


private[sound] object SoundBuses {
  /** `master`, `outside` and `flat` */
  inline val standing = 3
}
