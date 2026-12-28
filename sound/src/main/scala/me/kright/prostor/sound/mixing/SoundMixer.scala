package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.{SoundBlock, SoundBus, SoundSpace, SpaceBlock, SpaceListener, TwoSpeakers}

/** Makes blocks of what the loop has told last. One thread at a time, and nothing is allocated. */
private[sound] final class SoundMixer(tables: SoundTables) {
  private val voices = Array.tabulate(SoundTable.sources)(new VoiceTrack(_))
  val listener: SpaceListener = new SpaceListener
  listener.isRecorded = tables.isRecorded
  private val sources = Array.tabulate(SoundTable.sources)(new SourceTrack(_, listener))
  private val flats = Array.tabulate(SoundTable.flats)(new FlatTrack(_))
  val buses: Array[BusTrack] = Array.fill(SoundBus.most)(new BusTrack)
  val limiter = new Limiter

  private val head = new Motion(7)
  private var isHeadKnown = false
  private var cuts = 0
  private var frame = 0L
  /** when the block ends, by [[SoundTables.now]] */
  private var time = 0.0
  private var number = 0L
  /** of all that has a place: 0 in a pause, and where the loop has stopped */
  private var whole = 0.0
  /** blocks since then: a space rings for some, and after that nothing is asked */
  private var still = SpaceBlock.ringBlocks
  /** of everything */
  private var gain = 1.0
  private var plainUntil = 0L
  /** late blocks of computed voices that this block may still make */
  private var lateLeft = 0

  /** it fades, and what comes after four blocks is silence */
  @volatile var isLeaving = false
  /** what a space has thrown last */
  @volatile var spaceFault: String | Null = null
  /** blocks in which a stream had not been decoded yet */
  @volatile var lateStreams = 0L

  /** by the device: a share of the time that a block sounds */
  @volatile var load = 0.0
  /** by the device: how often the card had nothing to play in the middle of a sound */
  @volatile var gaps = 0L
  /** by the device: why there is no card */
  @volatile var refusal: String | Null = null

  /** @param now when the block will end, by [[SoundTables.now]]
   * @param out left, right, left, right, … */
  def mix(now: Double, out: Array[Float]): Unit = {
    val table = tables.newest()
    number += 1
    time += SoundBlock.seconds
    val isTimeNew = Math.abs(now - time) > SoundMixer.lost
    if (isTimeNew) time = now else time += (now - time) * SoundMixer.pull

    val isTableNew = frame != table.frame
    frame = table.frame
    if (frame > 0) mixPlaced(table, isTableNew, isTimeNew)
    mixFlat(table)
    mixBuses(table)
    finish(out)
  }

  private def mixPlaced(table: SoundTable, isTableNew: Boolean, isTimeNew: Boolean): Unit = {
    val seconds = time - table.time
    val before = whole
    whole = if (table.isPaused || seconds > SoundMixer.longest) Math.max(0.0, whole - 1.0 / SoundPath.fadeBlocks) else Math.min(1.0, whole + 1.0 / SoundPath.fadeBlocks)
    still = if (before == 0 && whole == 0) Math.min(still + 1, SpaceBlock.ringBlocks + 1) else 0
    val isAsleep = still > SpaceBlock.ringBlocks

    if (cuts != table.cuts || !isHeadKnown || before == 0) head.jump(table.head, 0, seconds) else head.advance(table.head, 0, seconds, isTableNew || isTimeNew)
    listener.isCut = cuts != table.cuts
    cuts = table.cuts
    isHeadKnown = true
    listener.x = head.now(0)
    listener.y = head.now(1)
    listener.z = head.now(2)
    listener.s = head.now(3)
    listener.xy = head.now(4)
    listener.xz = head.now(5)
    listener.yz = head.now(6)

    var i = 0
    while (i < sources.length) {
      sources(i).follow(table, tables)
      i += 1
    }
    if (!isAsleep) {
      lateLeft = SoundMixer.lateOfComputed
      i = 0
      while (i < voices.length) {
        if (table.voices(i) != null) advance(table, i, isTableNew)
        i += 1
      }
      mixSources(table, seconds, isTableNew || isTimeNew, before)
      endVoices(table)
    }
    i = 0
    while (i < sources.length) {
      sources(i).finish(tables, isAsleep)
      i += 1
    }
  }

  private def advance(table: SoundTable, slot: Int, isTableNew: Boolean): Unit = {
    val track = voices(slot)
    if (track.run != table.voiceRuns(slot)) {
      var delay = 0.0
      var k = 0
      while (k < sources.length) {
        if (sources(k).isHeard && sources(k).voice == slot) delay = Math.max(delay, sources(k).delayTold(table, head))
        k += 1
      }
      track.begin(table, delay)
      k = 0
      while (k < sources.length) {
        if (sources(k).isHeard && sources(k).voice == slot) sources(k).sent = 1
        k += 1
      }
    } else if (isTableNew) track.follow()
    if (hasSource(slot)) {
      if (table.voices(slot).nn.voice.isClip) track.render(table, sources, number, atOnce = SoundMixer.lateOfClip)
      else lateLeft -= track.render(table, sources, number, atOnce = lateLeft)
    }
  }

  private def hasSource(slot: Int): Boolean = {
    var k = 0
    while (k < sources.length) {
      if (sources(k).isHeard && sources(k).voice == slot) return true
      k += 1
    }
    false
  }

  private def mixSources(table: SoundTable, seconds: Double, isNew: Boolean, before: Double): Unit = {
    val space = if (number < plainUntil) TwoSpeakers else table.space
    var i = 0
    while (i < sources.length) {
      val source = sources(i)
      if (source.isHeard && voices(source.voice).isWhole) {
        source.move(table, voices(source.voice), head, seconds, isNew, isSnap = before == 0 && whole > 0)
        mixSource(source, before, space, buses(table.sourceBuses(i)), gainUntilOutside(table, table.sourceBuses(i)))
      }
      i += 1
    }
    if (space ne TwoSpeakers) {
      answer(space, before)
      checkBuses(table.buses)
    }
  }

  /** as the last block ended */
  private def gainUntilOutside(table: SoundTable, of: Int): Double = {
    var gain = 1.0
    var bus = of
    while (bus > PlacedSounds.outside) {
      gain *= buses(bus).gain
      bus = table.busParents(bus)
    }
    gain
  }

  private def answer(space: SoundSpace, before: Double): Unit = {
    val bus = buses(PlacedSounds.outside)
    listener.from = before
    listener.to = whole
    listener.left = bus.left
    listener.right = bus.right
    try if (space.answer(listener)) bus.isTouched = true catch { case e: Throwable => fail(e.toString) }
  }

  /** what a space has spoiled is silent for this block, and two speakers are there in its place for a second */
  private def checkBuses(count: Int): Unit = {
    var i = 0
    while (i < count) {
      val bus = buses(i)
      if (bus.isTouched && !(Samples.areFinite(bus.left) && Samples.areFinite(bus.right))) {
        bus.clear()
        fail("it has made what is no number")
      }
      i += 1
    }
  }

  private def mixSource(source: SourceTrack, before: Double, space: SoundSpace, bus: BusTrack, busGain: Double): Unit =
    try source.mix(before, whole, space, bus, busGain) catch { case e: Throwable => fail(e.toString) }

  private def fail(fault: String): Unit = {
    spaceFault = fault
    plainUntil = number + SoundMixer.retryBlocks
  }

  private def endVoices(table: SoundTable): Unit = {
    var i = 0
    while (i < voices.length) {
      if (table.voices(i) != null && voices(i).isWhole) {
        var read = Double.MaxValue
        var k = 0
        while (k < sources.length) {
          if (sources(k).isHeard && sources(k).voice == i) read = Math.min(read, sources(k).heardTo)
          k += 1
        }
        if (read != Double.MaxValue && voices(i).isOver(read)) tables.voicesEnded.set(i, voices(i).run)
      }
      i += 1
    }
  }

  private def mixFlat(table: SoundTable): Unit = {
    var i = 0
    while (i < flats.length) {
      if (flats(i).mix(table, tables, buses)) lateStreams += 1
      i += 1
    }
  }

  private def mixBuses(table: SoundTable): Unit = {
    var i = table.buses - 1
    while (i > 0) {
      val bus = buses(i)
      if (bus.finish(table, i, number)) {
        bus.addTo(buses(table.busParents(i)))
        bus.clear()
      }
      i -= 1
    }
    if (table.buses > 0) buses(0).finish(table, 0, number)
  }

  private def finish(out: Array[Float]): Unit = {
    val master = buses(0)
    limiter.process(master.left, master.right)
    val from = gain
    gain = if (isLeaving) Math.max(0.0, gain - 1.0 / SoundPath.fadeBlocks) else Math.min(1.0, gain + 1.0 / SoundPath.fadeBlocks)
    val step = ((gain - from) / SoundBlock.frames).toFloat
    var i = 0
    while (i < SoundBlock.frames) {
      val now = if (from == 1 && gain == 1) 1f else from.toFloat + step * (i + 1)
      out(2 * i) = master.left(i) * now
      out(2 * i + 1) = master.right(i) * now
      i += 1
    }
    master.clear()
  }
}


private[sound] object SoundMixer {
  /** So many late blocks of a clip at once: they are copied. Those of computed voices are shared by all, for what they cost nobody knows. */
  private inline val lateOfClip = 32
  private inline val lateOfComputed = 64
  /** what has failed is asked again after a second */
  inline val retryBlocks = 188
  /** seconds: places are reckoned on for so long without a frame */
  private inline val longest = 0.2
  /** seconds: a clock so far off is set, a nearer one is pulled gently, for a clock that jumps bends every tone */
  private inline val lost = 0.1
  private inline val pull = 0.01
}
