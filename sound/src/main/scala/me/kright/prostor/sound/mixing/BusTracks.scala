package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.SoundBus

/** The mixer's side of all buses: which goes into which, and so in which order they are made. */
private[sound] final class BusTracks {
  private val tracks = Array.fill(SoundBus.most)(new BusTrack)
  private[mixing] val echoes = new EchoTrack(this)
  /** indices, each before those it goes into: so `master` is the last */
  private val order = new Array[Int](SoundBus.most)
  private var count = 0
  /** how many of those that go into it have no place in `order` yet, -1 for one that has */
  private val feeders = new Array[Int](SoundBus.most)

  /** by the index of a bus */
  def apply(index: Int): BusTrack = tracks(index)

  /** once a block, before anything sounds */
  private[mixing] def follow(table: SoundTable, isTableNew: Boolean): Unit = {
    if (isTableNew) {
      letGo(table)
      begin(table)
    }
    var i = 1
    while (i < tracks.length) {
      val track = tracks(i)
      if (track.run != 0 && track.before < 0 && track.parent != table.busParents(i)) turn(track, table.busParents(i))
      i += 1
    }
  }

  /** those that have been told to be done: they are plain, so nobody hears that what went through them goes past them now */
  private def letGo(table: SoundTable): Unit = {
    var k = 0
    while (k < count) {
      val gone = order(k)
      if (tracks(gone).run != table.busRuns(gone)) {
        tracks(gone).run = 0
        val parent = tracks(gone).parent
        var i = 0
        while (i < tracks.length) {
          if (tracks(i).parent == gone) tracks(i).parent = parent
          if (tracks(i).before == gone) tracks(i).before = parent
          i += 1
        }
        echoes.pass(gone, parent)
      }
      k += 1
    }
  }

  private def begin(table: SoundTable): Unit = {
    var isChanged = false
    var i = 0
    while (i < tracks.length) {
      if (tracks(i).run != table.busRuns(i)) {
        tracks(i).begin(table.busRuns(i), table.busParents(i))
        isChanged = true
      }
      i += 1
    }
    if (isChanged || count != used) arrange()
  }

  /** It is heard in both for 20 ms. If that is a ring, for others turn about at the same time, it waits for them. */
  private def turn(track: BusTrack, to: Int): Unit = {
    track.before = track.parent
    track.parent = to
    track.share = 0
    if (!arrange()) {
      track.parent = track.before
      track.before = -1
      track.share = 1
      arrange()
    }
  }

  private def used: Int = {
    var count = 0
    var i = 0
    while (i < tracks.length) {
      if (tracks(i).run != 0) count += 1
      i += 1
    }
    count
  }

  /** @return false if some go into each other in a ring */
  private def arrange(): Boolean = {
    java.util.Arrays.fill(feeders, 0)
    var i = 0
    while (i < tracks.length) {
      if (tracks(i).run != 0) feed(i, 1) else feeders(i) = -1
      i += 1
    }
    count = 0
    i = tracks.length - 1
    while (i >= 0) {
      if (feeders(i) == 0) {
        order(count) = i
        count += 1
        feed(i, -1)
        feeders(i) = -1
        i = tracks.length
      }
      i -= 1
    }
    count == used
  }

  private def feed(from: Int, change: Int): Unit = if (from > 0) {
    val track = tracks(from)
    feeders(track.parent) += change
    if (track.before >= 0) feeders(track.before) += change
  }

  /** What walls get of a bus, as the last block ended: the gains of those up to `outside`, but for those that its echoes pass themselves, so that no volume turns them down twice. */
  private[mixing] def gainBeforeEchoes(of: Int, echoBus: Int): Double = {
    var gain = 1.0
    var bus = of
    while (bus != 0 && bus != PlacedSounds.outside && !isPassed(bus, echoBus)) {
      gain *= tracks(bus).gain
      bus = tracks(bus).parent
    }
    gain
  }

  /** whether what comes out of the bus `from` goes through `bus`, itself too */
  private def isPassed(bus: Int, from: Int): Boolean = {
    var at = from
    while (at != 0 && at != bus) at = tracks(at).parent
    at == bus
  }

  /** @return false if there was one with what is no number: it is silent for this block */
  private[mixing] def clearSpoiled(): Boolean = {
    var areWhole = true
    var i = 0
    while (i < tracks.length) {
      val track = tracks(i)
      if (track.isTouched && !(Samples.areFinite(track.left) && Samples.areFinite(track.right))) {
        track.clear()
        areWhole = false
      }
      i += 1
    }
    areWhole
  }

  /** all of them into `master`
   *
   * @param number of the block */
  private[mixing] def mix(table: SoundTable, tables: SoundTables, number: Long): Unit = {
    var k = 0
    while (k < count) {
      val i = order(k)
      val track = tracks(i)
      val isHeard = track.finish(table, i, number)
      if (i != 0) {
        send(track, isHeard)
        if (table.isBusClosed(i) && track.isPlain && track.parent == table.busParents(i)) tables.busesDone.set(i, track.run)
      }
      k += 1
    }
  }

  private def send(track: BusTrack, isHeard: Boolean): Unit = if (track.before < 0) {
    if (isHeard) {
      track.addTo(tracks(track.parent))
      track.clear()
    }
  } else {
    val from = track.share
    track.share = Math.min(1.0, from + 1.0 / SoundPath.fadeBlocks)
    if (isHeard) {
      track.addTo(tracks(track.before), 1 - from, 1 - track.share)
      track.addTo(tracks(track.parent), from, track.share)
      track.clear()
    }
    if (track.share == 1) track.before = -1
  }
}
