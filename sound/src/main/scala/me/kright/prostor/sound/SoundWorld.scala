package me.kright.prostor.sound

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.sound.mixing.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** All that sounds in a game, for one head. It makes no sound by itself: a [[SoundDevice]] mixes it, or a [[SoundRecording]]. All calls are of one thread, that of the loop,
 * and what is set holds from the next [[next]] on. */
final class SoundWorld {
  /** the last before the output, with a limiter behind it */
  val master: SoundBus = new SoundBus("master", null, new ArrayBuffer[SoundBus])
  /** of all that has a place and names no other */
  val outside: SoundBus = new SoundBus("outside", master)
  /** of all that has none */
  val flat: SoundBus = new SoundBus("flat", master)

  @volatile var settings: SoundSettings = SoundSettings()
  /** how sounds get to the ears */
  var space: SoundSpace = TwoSpeakers
  /** A tone so loud at the ears fills the output, as an exposure says which light is white. Less of it makes all that has a place louder. */
  var fullScaleDb: Double = 105

  private var table = SoundTable.usualAir
  private val placed = new PlacedSounds
  private val flats = new FlatSounds
  private var tables: SoundTables | Null = null
  private var ownMixer: SoundMixer | Null = null
  private var time = 0.0
  private var frame = 0L
  private var isPaused = true
  /** what the thread that decodes looks through: a new array each time it changes */
  @volatile private[sound] var streams: Array[FlatSound] = Array.empty

  def air: SoundAir = table.air

  /** half a millisecond each time */
  def air_=(air: SoundAir): Unit = if (air != table.air) table = new AirTable(air)

  /** A thing in the world sounds.
   *
   * @param levelDb its loudest tenth of a second, a metre away: speech has 60, a bell 90, a jet 130
   * @param bus     [[outside]] if null */
  def play(clip: SoundClip, place: Pga3dPoint, levelDb: Double, isLooped: Boolean = false, bus: SoundBus | Null = null, radius: Double = 0.3, reach: Double = 500): SoundSource =
    add(new SoundSource(new ClipVoice(clip, levelDb, isLooped), place, levelDb, bus = bus, radius = radius, reach = reach))

  /** Music, a click of a menu. It goes on in a pause.
   *
   * @param bus  [[flat]] if null
   * @param gain 1 for as it lies in the file */
  def playFlat(sound: SoundClip | SoundStream, bus: SoundBus | Null = null, gain: Double = 1, isLooped: Boolean = false): FlatSound = {
    val on = busOf(bus, flat)
    val made = sound match {
      case clip: SoundClip => new FlatSound(clip, null, on, gain, isLooped)
      case stream: SoundStream =>
        stream.begin(isLooped)
        val made = new FlatSound(null, stream, on, gain, isLooped)
        streams = streams :+ made
        made
    }
    flats.sounds += made
    made
  }

  /** A source of a voice of yours, or one more of a voice that has some. */
  def add(source: SoundSource): SoundSource = {
    busOf(source.bus, outside)
    require(!source.isAdded, "a source that has not been added yet: make a new one")
    placed.add(source)
    source.isAdded = true
    source
  }

  /** Once a frame, after things have moved.
   *
   * @param dt    seconds since the last frame for who plays, in slow motion too; 0 is a pause: all that has a place fades and stands
   * @param head  the axes of the listener: x to the left, y up, z ahead; one for all displays, in VR the point between the eyes
   * @param isCut another view or another world: nothing has moved, and no tone bends */
  def next(dt: Double, head: Pga3dMotor, isCut: Boolean = false): Unit = {
    if (!(dt >= 0 && dt.isFinite)) throw new IllegalArgumentException(s"$dt s since the last frame")
    if (!head.normSquare.isFinite || !(head.bulkNormSquare > 0)) throw new IllegalArgumentException(s"the head is at no place: $head")

    placed.follow(head, dt, isCut)
    val floor = Math.pow(10, (fullScaleDb - SoundWorld.quietestDb) / 10)
    placed.next(dt, isCut, table, settings.heard, floor, tables)
    flats.next(dt, tables)
    if (tables == null) closeStreams()
    if (streams.exists(SoundWorld.isOver)) streams = streams.filterNot(SoundWorld.isOver)
    val wasPaused = isPaused
    isPaused = dt == 0
    val toMixer = tables
    if (toMixer != null) {
      follow(toMixer.now, dt, wasPaused)
      write(toMixer.toWrite)
      toMixer.publish()
    }
  }

  /** why a sound is heard as it is or is not, in words: by the last [[next]] */
  def explain(source: SoundSource): String = SoundReport.explain(source, this, placed, table)

  /** what is heard, by its level, the buses, and what is wrong, in lines */
  def report: String = SoundReport.of(this, placed, flats, table)

  private[sound] def isStanding: Boolean = isPaused

  private[sound] def mixer: SoundMixer | Null = ownMixer

  private[sound] def buses: ArrayBuffer[SoundBus] = master.all

  /** by one thread at a time, again and again while somebody mixes */
  private[sound] def decode(): Unit = {
    closeStreams()
    val playing = streams
    var i = 0
    while (i < playing.length) {
      if (!playing(i).hasEnded) playing(i).stream.nn.fill()
      i += 1
    }
  }

  /** those that were stopped: one that has come to its end has done it itself */
  private def closeStreams(): Unit = {
    val playing = streams
    var i = 0
    while (i < playing.length) {
      if (playing(i).hasEnded) playing(i).stream.nn.close()
      i += 1
    }
  }

  /** a mixer for a device or a recording, one at a time */
  private[sound] def attach(isRecorded: Boolean): (SoundTables, SoundMixer) = {
    require(tables == null, "one SoundDevice or SoundRecording at a time for a world: close the other first")
    val toMixer = new SoundTables(isRecorded)
    val made = new SoundMixer(toMixer)
    tables = toMixer
    ownMixer = made
    frame = 0
    (toMixer, made)
  }

  /** after the mixer has made its last block and the thread that decodes has ended */
  private[sound] def detach(): Unit = {
    tables = null
    ownMixer = null
    placed.forgetMixer()
    flats.forgetMixer()
    closeStreams()
  }

  /** the time of the frames is that of the clock, but goes as evenly as `dt` */
  private def follow(now: Double, dt: Double, wasPaused: Boolean): Unit = {
    val expected = time + dt
    val error = now - expected
    time = if (frame == 0 || wasPaused || isPaused || Math.abs(error) > SoundWorld.lost) now else expected + error * SoundWorld.pull
    frame += 1
  }

  private def write(to: SoundTable): Unit = {
    to.frame = frame
    to.time = time
    to.isPaused = isPaused
    to.air = table
    to.space = space
    to.fullScale = 1 / (SoundLevel.pascals(fullScaleDb) * Math.sqrt(2))
    placed.write(to)
    flats.write(to)
    to.buses = buses.size
    var i = 0
    while (i < to.buses) {
      val bus = buses(i)
      val parent = bus.parent
      to.busParents(i) = if (parent == null) 0 else parent.index
      to.busGains(i) = Samples.gain(bus.gain) * settings.volume(bus.name)
      to.busEffects(i) = bus.effects
      i += 1
    }
  }

  private def busOf(bus: SoundBus | Null, usual: SoundBus): SoundBus = {
    val on = if (bus == null) usual else bus
    require(on.all eq master.all, s"a bus of this world, not ${on.name} of another")
    on
  }
}


object SoundWorld {
  /** under the full output: what is quieter at the ears is not mixed */
  private[sound] inline val quietestDb = 100
  private def isOver(sound: FlatSound): Boolean = sound.hasEnded && sound.stream.nn.isClosed

  /** seconds: a frame so far off its clock has been a stall */
  private inline val lost = 0.05
  private inline val pull = 0.02
}
