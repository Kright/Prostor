package me.kright.prostor.sound.mixing

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.sound.*
import me.kright.prostor.sound.mixing.PlacedSounds.freeSlot

import scala.collection.mutable.ArrayBuffer

/** The loop's side of all that has a place: chooses who is heard, and gives them slots. */
private[sound] final class PlacedSounds {
  val voices = new ArrayBuffer[PlayingVoice]
  private val chooser = new VoiceChooser
  /** from the strongest */
  private val order = new Array[PlayingVoice | Null](VoiceChooser.most)
  private val pool = new RingPool
  private val heardVoices = new Array[PlayingVoice | Null](SoundTable.sources)
  private val heardSources = new Array[SoundSource | Null](SoundTable.sources)
  private val voiceRuns = new Array[Int](SoundTable.sources)
  private val voiceAges = new Array[Long](SoundTable.sources)
  private val sourceRuns = new Array[Int](SoundTable.sources)

  private var frame = 0L
  /** x, y, z and s, xy, xz, yz, then their change a second */
  private val head = new Array[Double](14)
  /** 0 before the first frame, 1 when its place is known, 2 when its speed is */
  private var known = 0
  private var cuts = 0

  def add(source: SoundSource): Unit = {
    val voice = source.voice
    val now = voice.playing
    val playing = if (now != null) now else {
      val made = new PlayingVoice(voice, owner = this)
      voice.playing = made
      voices += made
      made
    }
    require(playing.owner eq this, "a voice sounds in one world: this one has sources in another, so make a new voice or stop them there")
    require(playing.sources.size < PlacedSounds.mostOfVoice, s"${PlacedSounds.mostOfVoice} sources of one voice at most")
    playing.sources += source
  }

  /** the mixer has gone, and with it all it had been given */
  def forgetMixer(): Unit = {
    for (i <- 0 until SoundTable.sources) {
      val source = heardSources(i)
      if (source != null) free(source)
      val voice = heardVoices(i)
      if (voice != null) voice.slot = -1
      heardVoices(i) = null
      voiceRuns(i) = 0
      sourceRuns(i) = 0
    }
  }

  /** where the head is and how it goes
   *
   * @param dt 0 in a pause */
  def follow(pose: Pga3dMotor, dt: Double, isCut: Boolean): Unit = {
    val place = pose.origin
    // a rotor and its negative turn alike: the nearer one
    val side = if (pose.s * head(3) + pose.xy * head(4) + pose.xz * head(5) + pose.yz * head(6) < 0) -1.0 else 1.0
    val isJump = known == 2 && dt > 0 && {
      PlacedSounds.hasLeapt((place.x - head(0)) / dt, (place.y - head(1)) / dt, (place.z - head(2)) / dt, head(7), head(8), head(9))
    }
    if (known == 0 || isCut || isJump) {
      java.util.Arrays.fill(head, 7, 14, 0.0)
      known = 1
      cuts += 1
    } else if (dt > 0) {
      head(7) = (place.x - head(0)) / dt
      head(8) = (place.y - head(1)) / dt
      head(9) = (place.z - head(2)) / dt
      head(10) = (side * pose.s - head(3)) / dt
      head(11) = (side * pose.xy - head(4)) / dt
      head(12) = (side * pose.xz - head(5)) / dt
      head(13) = (side * pose.yz - head(6)) / dt
      // the way it has come is known now, and what had been reckoned without it is wrong
      if (known == 1 && !isStill) cuts += 1
      known = 2
    }
    head(0) = place.x
    head(1) = place.y
    head(2) = place.z
    head(3) = side * pose.s
    head(4) = side * pose.xy
    head(5) = side * pose.xz
    head(6) = side * pose.yz
  }

  private def isStill: Boolean = {
    var i = 7
    while (i < 14 && head(i) == 0) i += 1
    i == 14
  }

  /** places, ends and who is loudest
   *
   * @param tables null while nobody mixes
   * @param floor  the power at the ears below which nobody is chosen */
  def next(dt: Double, isCut: Boolean, air: AirTable, heard: Int, floor: Double, tables: SoundTables | Null): Unit = {
    frame += 1
    if (tables != null) takeBack(tables)

    chooser.begin(heard)
    var i = 0
    while (i < voices.size) {
      val playing = voices(i)
      move(playing, dt, isCut, air)
      if (playing.sources.isEmpty) {
        playing.voice.playing = null
        val last = voices.remove(voices.size - 1)
        if (last ne playing) voices(i) = last
      } else {
        if (playing.power > floor && dt > 0) chooser.offer(playing, playing.power * (if (playing.isHeard) PlacedSounds.favour else 1.0))
        i += 1
      }
    }
    if (tables != null && dt > 0) choose(heard, air)
  }

  /** what the mixer reads */
  def write(table: SoundTable): Unit = {
    table.cuts = cuts
    System.arraycopy(head, 0, table.head, 0, head.length)
    var i = 0
    while (i < SoundTable.sources) {
      val playing = heardVoices(i)
      table.voices(i) = playing
      table.voiceRuns(i) = voiceRuns(i)
      table.voiceAges(i) = voiceAges(i)
      if (playing != null) {
        playing.voice.write(playing.row)
        if (table.controls(i).length < playing.row.length) table.controls(i) = new Array[Double](playing.row.length)
        System.arraycopy(playing.row, 0, table.controls(i), 0, playing.row.length)
      }
      val source = heardSources(i)
      table.sources(i) = source
      table.sourceRuns(i) = if (source == null) 0 else sourceRuns(i)
      if (source != null) writeSource(source, i, table)
      i += 1
    }
  }

  /** heard now, for a report */
  def heardAt(slot: Int): SoundSource | Null = heardSources(slot)

  private def writeSource(source: SoundSource, i: Int, table: SoundTable): Unit = {
    val bus = source.bus
    table.sourceVoices(i) = source.voice.playing.nn.slot
    table.sourceOutputs(i) = source.output
    table.sourceBuses(i) = if (bus == null) PlacedSounds.outside else bus.heard.index
    table.sourceJumps(i) = source.jumps
    table.isCarried(i) = source.isCarried
    table.isLeaving(i) = source.isLeaving
    table.rings(i) = source.ring
    val at = i * SoundTable.places
    table.places(at) = source.x
    table.places(at + 1) = source.y
    table.places(at + 2) = source.z
    table.places(at + 3) = source.alongX
    table.places(at + 4) = source.alongY
    table.places(at + 5) = source.alongZ
    table.places(at + 6) = Samples.gain(source.gain)
    table.places(at + 7) = source.radius
    table.places(at + 8) = source.reach
    table.echoGains(i) = if (source.echoDb == 0) 1 else Samples.gain(SoundLevel.gain(source.echoDb))
    table.directivities(i) = source.directivity
    val ahead = i * SoundTable.aheads
    table.aheads(ahead) = source.aheadX
    table.aheads(ahead + 1) = source.aheadY
    table.aheads(ahead + 2) = source.aheadZ
    table.aheads(ahead + 3) = source.turnX
    table.aheads(ahead + 4) = source.turnY
    table.aheads(ahead + 5) = source.turnZ
  }

  /** what has faded, and clips that have been heard to the end */
  private def takeBack(tables: SoundTables): Unit = {
    var i = 0
    while (i < SoundTable.sources) {
      val playing = heardVoices(i)
      if (playing != null && tables.voicesEnded.get(i) == voiceRuns(i)) {
        var k = 0
        while (k < playing.sources.size) {
          playing.sources(k).stop()
          k += 1
        }
      }
      val source = heardSources(i)
      if (source != null && tables.sourcesDone.get(i) == sourceRuns(i)) free(source)
      i += 1
    }
    i = 0
    while (i < SoundTable.sources) {
      val playing = heardVoices(i)
      if (playing != null && !hasHeardSource(playing)) {
        playing.slot = -1
        heardVoices(i) = null
      }
      i += 1
    }
  }

  private def sourcesWithoutSlot(playing: PlayingVoice): Int = {
    var count = 0
    var k = 0
    while (k < playing.sources.size) {
      if (playing.sources(k).slot < 0) count += 1
      k += 1
    }
    count
  }

  private def hasHeardSource(playing: PlayingVoice): Boolean = {
    var k = 0
    while (k < playing.sources.size) {
      if (playing.sources(k).slot >= 0) return true
      k += 1
    }
    false
  }

  private def free(source: SoundSource): Unit = {
    heardSources(source.slot) = null
    pool.give(source.ring.nn)
    source.ring = null
    source.slot = -1
    source.isLeaving = false
  }

  /** its places, and its power at the ears; its sources that have ended go */
  private def move(playing: PlayingVoice, dt: Double, isCut: Boolean, air: AirTable): Unit = {
    val length = playing.voice.length
    if (playing.age >= 0) playing.age += dt * SoundBlock.rate else if (dt > 0) playing.age = 0
    playing.power = 0
    var k = 0
    while (k < playing.sources.size) {
      val source = playing.sources(k)
      if (!source.directivity.isNone) turn(source, dt, isCut)
      place(source, dt, isCut)
      // nobody looks what stands before a sound that is not heard, so it is taken for free again little by little
      if (source.slot < 0 && source.passing < 1) source.passing = Math.min(1.0, source.passing + dt / PlacedSounds.forgotten)
      val x = source.x - head(0)
      val y = source.y - head(1)
      val z = source.z - head(2)
      val square = x * x + y * y + z * z
      source.distanceSquare = square
      source.towards = if (source.directivity.isNone) 1 else {
        val behind = PlacedSounds.behind(source.aheadX, source.aheadY, source.aheadZ, x, y, z, source.radius)
        Math.pow(10, Math.max(source.directivity.lowDb, source.directivity.highDb) * behind / 10)
      }
      if (playing.slot < 0 && playing.age > length && playing.age > length + Math.sqrt(square) / air.air.speed * SoundBlock.rate) source.isStopped = true
      if (source.isStopped && source.slot < 0) {
        source.end()
        playing.sources.remove(k)
      } else {
        if (source.isStopped) source.isLeaving = true
        else if (source.known > 0 && square < source.reach * source.reach) playing.power += powerOf(source, air)
        k += 1
      }
    }
  }

  /** squared, over 20 µPa */
  def powerOf(source: SoundSource, air: AirTable): Double = {
    val near = Math.max(source.distanceSquare, source.radius * source.radius)
    // e to the minus loss, near enough while a kilometre takes a few decibels, and no root of what is near
    val lost = if (source.isCarried || near < 400) 1.0 else 1 + air.loss * Math.sqrt(near) / 4
    val gain = Samples.gain(source.gain) * SourceTrack.edge(source.distanceSquare, source.reach)
    source.power * source.passing * source.towards * gain * gain / (near * lost * lost * lost * lost)
  }

  /** before [[place]], which counts what is known */
  private def turn(source: SoundSource, dt: Double, isCut: Boolean): Unit = {
    val told = source.ahead
    val long = told.norm
    val one = if (long > 1e-9 && long < Double.PositiveInfinity) 1 / long else 0.0
    val (x, y, z) = (told.x * one, told.y * one, told.z * one)
    val isKnown = dt > 0 && !isCut && source.known > 0 && {
      val square = (x - source.aheadX) * (x - source.aheadX) + (y - source.aheadY) * (y - source.aheadY) + (z - source.aheadZ) * (z - source.aheadZ)
      square < PlacedSounds.mostTurn * PlacedSounds.mostTurn
    }
    source.turnX = if (isKnown) (x - source.aheadX) / dt else 0
    source.turnY = if (isKnown) (y - source.aheadY) / dt else 0
    source.turnZ = if (isKnown) (z - source.aheadZ) / dt else 0
    source.aheadX = x
    source.aheadY = y
    source.aheadZ = z
  }

  private def place(source: SoundSource, dt: Double, isCut: Boolean): Unit = {
    val told: Pga3dPoint = source.place
    if (!(told.x + told.y + told.z).isFinite) {
      source.known = 0
      source.alongX = 0
      source.alongY = 0
      source.alongZ = 0
      return
    }
    if (source.isCarried != source.wasCarried) {
      source.wasCarried = source.isCarried
      source.jumps += 1
    }
    if (dt > 0 && source.known > 0 && !isCut) {
      val x = (told.x - source.x) / dt
      val y = (told.y - source.y) / dt
      val z = (told.z - source.z) / dt
      val square = x * x + y * y + z * z
      if (source.known == 2 && PlacedSounds.hasLeapt(x, y, z, source.alongX, source.alongY, source.alongZ)) {
        source.alongX = 0
        source.alongY = 0
        source.alongZ = 0
        source.known = 1
        source.jumps += 1
      } else {
        source.alongX = x
        source.alongY = y
        source.alongZ = z
        // the way it has come is known now, and what had been reckoned without it is wrong
        if (source.known == 1 && square > 0) source.jumps += 1
        source.known = 2
      }
    }
    if (source.known == 0) source.known = 1
    source.x = told.x
    source.y = told.y
    source.z = told.z
  }

  private def choose(heard: Int, air: AirTable): Unit = {
    var sources = 0
    val count = chooser.count
    var i = count - 1
    while (i >= 0) {
      order(i) = chooser.takeWeakest()
      i -= 1
    }
    i = 0
    while (i < count) {
      val playing = order(i).nn
      if (sources + playing.sources.size <= heard) {
        sources += playing.sources.size
        playing.chosenIn = frame
      }
      i += 1
    }

    i = 0
    while (i < SoundTable.sources) {
      val source = heardSources(i)
      if (source != null && source.voice.playing.nn.chosenIn != frame) source.isLeaving = true
      i += 1
    }
    i = 0
    while (i < count) {
      val playing = order(i).nn
      if (playing.chosenIn == frame) begin(playing, air)
      order(i) = null
      i += 1
    }
  }

  /** gives slots to what has none, to all sources of a voice or to none; one that fades comes again after it */
  private def begin(playing: PlayingVoice, air: AirTable): Unit = {
    if (sourcesWithoutSlot(playing) > PlacedSounds.freeSlots(heardSources)) return
    if (playing.slot < 0) {
      val slot = freeSlot(heardVoices)
      if (slot < 0) return
      playing.slot = slot
      if (playing.block == null) playing.block = new SoundBlock(playing.voice.controls, playing.voice.outputs)
      heardVoices(slot) = playing
      voiceRuns(slot) += 1
      voiceAges(slot) = playing.age.toLong
    }
    var k = 0
    while (k < playing.sources.size) {
      val source = playing.sources(k)
      if (source.slot < 0) {
        val slot = freeSlot(heardSources)
        source.slot = slot
        source.ring = pool.take(DelayRing.sizeFor(source.reach / air.air.speed * SoundBlock.rate))
        heardSources(slot) = source
        sourceRuns(slot) += 1
      }
      k += 1
    }
  }
}


private[sound] object PlacedSounds {
  /** radians, near enough, in a frame: more is a leap and goes on nowhere */
  private inline val mostTurn = 0.5

  /** 0 for who is ahead of a source, 1 right behind it, evenly by the cosine; in its middle all is heard. As ahead if it has no side.
   *
   * @param x from the head to the source; y and z too */
  def behind(aheadX: Double, aheadY: Double, aheadZ: Double, x: Double, y: Double, z: Double, radius: Double): Double = {
    val long = Math.sqrt((aheadX * aheadX + aheadY * aheadY + aheadZ * aheadZ) * (x * x + y * y + z * z))
    if (!(long > 1e-9)) return 0
    val metres = Math.sqrt(x * x + y * y + z * z)
    (1 + (aheadX * x + aheadY * y + aheadZ * z) / long) / 2 * Math.min(1.0, metres / radius)
  }

  inline val mostOfVoice = 16
  /** the bus of a source that names none */
  inline val outside = 1
  /** 3 dB: who is heard goes only for one so much louder */
  private inline val favour = 2.0
  /** seconds until a sound behind a wall is offered as if there were none */
  private inline val forgotten = 5.0
  /** m/s: what goes faster has jumped, and so has what is faster or slower by `leap` than a frame ago */
  private inline val fastest = 340.0
  private inline val leap = 100.0

  /** @param x    and so on, m/s now
   * @param wasX and so on, a frame ago */
  private def hasLeapt(x: Double, y: Double, z: Double, wasX: Double, wasY: Double, wasZ: Double): Boolean =
    x * x + y * y + z * z > fastest * fastest || (x - wasX) * (x - wasX) + (y - wasY) * (y - wasY) + (z - wasZ) * (z - wasZ) > leap * leap

  private def freeSlots(slots: Array[? <: AnyRef | Null]): Int = {
    var count = 0
    var i = 0
    while (i < slots.length) {
      if (slots(i) == null) count += 1
      i += 1
    }
    count
  }

  private def freeSlot(slots: Array[? <: AnyRef | Null]): Int = {
    var i = 0
    while (i < slots.length) {
      if (slots(i) == null) return i
      i += 1
    }
    -1
  }
}
