# prostor-sound

Things in a world that sound: heard from their places, as late and as bent as their way through the air makes them; voices that are computed, music, buses with effects, and the sound card.
It is optional, beside `prostor-engine`, and needs none of it: no scene, no window. How it is made: `DESIGN.md`. Hear it: `sbt bell` and `sbt siren`, of `examples/small`, `sbt drift/run`, `sbt islands/run`. **For who wears headphones** there is a head, `prostor-acoustics`, and walls for everybody.

## 1. A first sound
```scala
val sound = new SoundWorld
val device = new SoundDevice(sound)                                                   // opens the card and mixes, on threads of its own
val bell = sound.play(SoundClip.read(Path.of("bell.ogg")), tower, levelDb = 90)
```
And in the loop, each frame, after things have moved:
```scala
bell.place = tower
sound.next(dt, head)
```
`head` is a `Pga3dMotor`, the listener in the axes of the engine: x to the left, y up, z ahead. In a `ProstorApp` it is `camera.pose`, `dt` is `app.dt`, and `app.scope(new SoundDevice(sound))` closes the device with the app.
**One head for any number of displays**; in VR the point between the eyes. Metres, seconds, hertz, decibels.

**All calls of a `SoundWorld` and what it gives come from one thread, that of the loop**, and what is set holds from the next `next` on. From any thread: `SoundClip.read`, `SoundStream.open`, `SoundDevice.names`, `device.last`. Read clips beside the loop, 10 ms for a second of music.

## 2. What has a place
```scala signatures
sound.play(clip, place, levelDb, isLooped = false, bus = null, radius = 0.3, reach = 500): SoundSource
new SoundSource(voice, place, levelDb, output = 0, bus = null, radius = 0.3, reach = 500, hasEcho = true)   // then sound.add(source)
source.place; source.gain = 1; source.isCarried = false; source.echoDb = 0; source.stop(): Unit; source.hasEnded: Boolean
source.directivity = Directivity.none; source.ahead = Pga3dVector(0, 0, 1); Directivity(lowDb, highDb, hertz = 1500)
```
- **`levelDb` is how loud the thing is, a metre away**, as a lamp has its candela: a whisper 30, speech 60, a car that passes 75 to 90, a bell 90, a shot 140. A clip is scaled to it by its loudest tenth of a second, however loud its file is.
- **`sound.fullScaleDb`, 105, is the level at the ears that fills the output**, as an exposure says which light is white. All too quiet though the volumes are up: less of it, 90 for a walk in a wood. A limiter keeps what is louder from breaking.
- Nearer than `radius` a thing grows no louder and is heard from all around: half the size of what sounds. At `reach` it is silent.
- **Its speed is told by nobody**: it is the change of `place`, and from it come the Doppler effect and the lateness. A leap, whose speed is another by 100 m/s than a frame ago, is crossfaded, without a howl. Over 250 m/s towards the listener no tone is right.
- **`isCarried`** for what rides with the listener, the engine of their own car, the wind at the helmet: no delay, no Doppler effect. Walls throw it back all the same, but for `hasEcho = false`, as of that wind.
- **`echoDb`**, how much louder walls get a thing than it is heard: 16 for the tyres of the car whose open seat one sits in, for its sills are between and a wall hears them from outside, 0 for its engine, which is as loud in the seat: [`voices/README.md`, 1](../voices/README.md#1-a-car) says by what. 0 for a closed cabin, which dulls what comes back as much, and for whoever stands outside.
- **Louder on one side**, as a horn, a loudspeaker, a mouth, the end of an exhaust:
```scala
horn.directivity = Directivity(lowDb = -3, highDb = -15, hertz = 700)
horn.ahead = Pga3dVector(0, 0, -1)
```
  `levelDb` is ahead of it; right behind it far below `hertz` so much is missing as `lowDb` says, far above it as `highDb`, and beside it half of that. `ahead` is in the world, so what turns tells it each frame, as its place; it does not click, whatever it does. `Directivity.pipe` is an exhaust.
  It holds for what is carried too, and for each place of the head. **Walls throw back the mean of all its sides**, however it stands: who is behind a horn in a street hears the street louder.
- Who has ended is let go by the world; who is looped sounds until `stop()`, which fades in 20 ms. A source is added once.

## 3. A voice that is computed
Its fields are the loop's; `write` takes them into a row of numbers, and `render` has that row alone, a few milliseconds later on another thread:
```scala
final class Motor extends SoundVoice(controls = 1, outputs = 2) {
  var rpm = 800.0
  private var turn = 0.0
  def write(row: Array[Double]): Unit = row(0) = rpm / 60
  def render(block: SoundBlock): Unit = {
    var i = 0
    while (i < block.frames) {
      turn = (turn + (block.from(0) + (block.to(0) - block.from(0)) * i / block.frames) / SoundBlock.rate) % 1
      block.pascals(0)(i) = (0.3 * Math.sin(4 * Math.PI * turn)).toFloat
      block.pascals(1)(i) = (1.5 * Math.pow(Math.sin(4 * Math.PI * turn), 5)).toFloat
      i += 1
    }
  }
}
```
```scala
val motor = new Motor
val intake = sound.add(new SoundSource(motor, hood, levelDb = 85, output = 0))
val exhaust = sound.add(new SoundSource(motor, pipe, levelDb = 95, output = 1))
motor.rpm = 3000
```
- It writes **pascals a metre away**: `SoundLevel.pascals(90)` is 0.63, by the mean square. `levelDb` of its source is the most it reaches, and serves the choice of who is heard; it scales nothing.
- Go evenly from `block.from` to `block.to`, else each frame is heard as a step. `render` allocates nothing, waits for nothing, and touches no field that `write` or the loop does.
- Outputs of one voice are computed at once, and heard together or not at all. A voice that is not heard is not asked, and goes on later with the state it had.
- A filter of your own that feeds back must reach 0 once what goes in has ended: numbers under 1e-38 take a hundred times as long on some processors. The bricks below do.
- One whose `render` throws or makes `nan` is silent alone, for a second at a time; `explain` tells what it threw. What `write` throws comes out of `next`.
- **A voice sounds in one world.** For a new level make new ones, or stop its sources and call `next` of the old world once.

**Bricks for it**, each asked once a sample; the numbers of the loop come in at `render`:
```scala
val fires = PulseTrain.even(ArraySeq(1.0, 0.8, 1.1, 0.9), seed = 1)                   // four cylinders, no two alike
val pipe = new Resonator(hertz = 160, octaves = 0.9)
val breath = new NoiseBand(hertz = 1300, octaves = 2.5, seed = 2)
val flow = fires.next(rounds = 3000.0 / 60 / 2 / SoundBlock.rate)                     // four strokes take two turns
val pascals = 40 * pipe.next(flow - flowBefore) + 0.02 * flow * breath.next()
```
```scala signatures
new PulseTrain(places, strengths, seed); PulseTrain.even(strengths, seed)
train.width; train.rise = 0.2; train.unevenness = 0.05; train.next(rounds): Double
train.later: Array[Double]; train.shares = null; new PulseShares(pushes); shares.tell(push, share): Unit
new Resonator(hertz, octaves); resonator.tune(hertz, octaves): Unit; resonator.next(in): Double
new NoiseBand(hertz, octaves, seed); noise.tune(hertz, octaves): Unit; noise.next(): Double
new Silencer(hertz); silencer.tune(hertz): Unit; silencer.next(in): Double
```
- A flow of air is heard by how fast it changes, so take the difference of two samples of a `PulseTrain`. **Pushes that are all alike buzz**: other strengths make the growl of a machine, `unevenness` the life in it.
- **A `Resonator` keeps its tone as the machine turns faster**, a pipe or a box, and that tells an engine from an organ. A `NoiseBand` has a mean square of 1, so times `SoundLevel.pascals(70)` it has 70 dB. **Alone it hisses**, whatever its band: let it go through a `Silencer`, 2 to 4 kHz.
- Ten noises cost 0.2 % of a core, ten resonators or silencers 0.4, ten trains of four pushes 1.2. **Whole engines, tyres, winds: [`prostor-voices`](../voices/README.md).**

## 4. Music and clicks of a menu
```scala
val music = new SoundBus("music", parent = sound.flat)
val track = sound.playFlat(SoundStream.open(file), music, isLooped = true)
track.gain = 0.7
```
```scala signatures
sound.playFlat(sound, bus = null, gain = 1, isLooped = false): FlatSound                    // of a SoundClip or a SoundStream
track.gain = 1; track.isHeld = false; track.heardSeconds: Double; track.stop(): Unit; track.hasEnded: Boolean
SoundClip.read(file: Path): SoundClip; SoundClip.read(bytes, name); SoundClip.of(seconds)(value)
SoundStream.open(file: Path): SoundStream; SoundStream.of(bytes, name); new SoundStream(decoder); stream.fault: Throwable | Null
```
No place and no decibels: as it lies in its file. **It goes on in a pause.** WAV of any kind and OGG with Vorbis, of any rate. A clip lies in memory, 192 KB a second and channel, and plays many times at once;
a stream is decoded as it plays, 0.7 MB beside its file, and plays once: open it again for more. Neither is closed.
A damaged file is refused with its name. **An OGG made to do harm may still crash the program**: take none from strangers.

**A button that stops the music and lets it go on, and one for the piece before:**
```scala
track.isHeld = !track.isHeld
val isBegun = track.heardSeconds > 3                                                  // the beginning of this piece, else the piece before
```
- **Held** it fades in 20 ms and stands; let go it rises as fast from the same sample. A pause of the world neither holds it nor lets it go, and `next(0, head)` is enough for the button to be heard. A stream is decoded until its store of 1.4 s is full, and no further. One may be held before its first `next`: then it begins later, with its first sample and without a fade.
- **`heardSeconds`** is what the mixer has taken of it, whatever its `gain`; cheap, and from any thread. Of what is looped it is the place within the piece, from 0 again each time round. It is ahead of the ears by what lies between mixer and card, `device.queue` and some 5 ms.
- To hear a stream from its beginning, stop it and open its file again.

**Another format, MP3 of a player's folder**, or music that is made as it goes: a `SoundDecoder` of yours. WAV and OGG are two of them.
```scala
final class Scale extends SoundDecoder {
  val (rate, channels) = (44_100, 1)
  private var next = 0
  def read(samples: Array[Float]): Int = {
    val count = Math.min(samples.length / channels, 4 * rate - next)
    for (i <- 0 until count) samples(i) = (0.3 * Math.sin(2 * Math.PI * 220 * (1 + (next + i) / rate) * (next + i) / rate)).toFloat
    next += count
    count
  }
  def rewind(): Unit = next = 0
}
```
```scala
val scale = new SoundStream(new Scale)
sound.playFlat(scale, music, isLooped = true)
```
```scala signatures
decoder.rate: Int; decoder.channels: Int; decoder.read(samples): Int; decoder.rewind(): Unit; decoder.close(): Unit
```
- `read` gives as many as it likes, left, right, left, right, up to the length of the array, and 0 at the end. Any rate from 4000 to 384 000, changed here to 48 kHz; one channel or two. `rewind` is asked at the end of what is looped, and joined without a gap.
- **Whose thread**: the first fifth of a second is read within `playFlat`, all else by `sound files`, never by two at once. From `playFlat` on touch nothing of it. Make what is slow, opening, looking for the length, before.
- **It may wait, for a disk or for another process, but not long**: 1.4 s lie ready, and after them this stream is silent until it goes on, `sound.report` counts that. All streams share the thread, so one that sleeps starves the others, and `device.close()` waits for it. It may allocate.
- **It throws, or says that it has read what cannot be**: its sound ends there, with what was read before, no other is touched, `stream.fault` keeps the words, and `track.hasEnded` tells that it is time for the next one. What is no number is silence.
- **`close()` is called once**, after the last `read`: at the end, after a fault, or after `track.stop()` and the frames in which it fades. Free there what is native. Who ends the game in the middle of a song stops the track and calls `next` once more, after `device.close()` if they like. One that was never played you close yourself.

## 5. Buses, effects, what a player sets
A tree under `sound.master`, with `sound.outside` for what has a place and `sound.flat` for what has none.
```scala
sound.outside.effects = ArraySeq(new LowPass(hertz = 900))                            // a closed car; empty in the open
sound.settings = sound.settings.withVolume("music", 0.5)
val kept = sound.settings.text
sound.settings = SoundSettings().changedBy(kept)
```
```scala signatures
new LowPass(hertz)                                                                    // hertz may change while it sounds
new Equalizer(lowDb = 0, highDb = 0, bands = ArraySeq.empty); EqualizerBand(hertz, db, octaves = 1)
new Compressor(fromDb = -30, ratio = 3, byDb = 6, attack = 0.01, release = 0.3)       // for who plays at night
SoundSettings(volumes = Map.empty, heard = 32, device = "")
```
`bus.gain` is the game's, the volume of `settings` the player's, 0 to 1; both glide. 32 buses, 8 effects on each, an instance on one bus alone; what an effect still rings with ends 1.5 s after the last sound of its bus.
`changedBy` passes over names it does not know and throws `IllegalArgumentException` for a value that cannot be: catch it if the file is a player's.
`SoundDevice.names()` are the cards for a menu, and `settings.device` one of them, taken while it plays. If it is not there, the usual card plays and `device.refusal` says so.
**A desk, on which a player turns knobs and sends a bus into another while all sounds**, without a click:
```scala
tyres.effects = ArraySeq(new Equalizer(highDb = -6), new Compressor(byDb = 9))        // at each turn of a knob, all of them new
tyres.parent = car
tyres.close()                                                                         // what plays into it goes on into `car`
```
```scala signatures
bus.gain = 1; bus.effects: ArraySeq[SoundEffect]; bus.parent: SoundBus | Null; bus.close(): Unit; bus.isClosed: Boolean
```
- **`effects` finds out by itself what has changed.** An instance that is told again goes on as it was. Between two of those, one more rises beside the sound, one that is missing falls, and **where some go and others come both get the same sound and their outputs are crossfaded**, 20 ms: a compressor in place of a compressor keeps the level, for it goes on from what the last one has measured. A list that is told meanwhile waits, and only the newest counts, so it may be another each frame.
  An effect that has moved past another falls first and then comes at its new place, 40 ms.
- **`parent`** may be another at any time, of any bus but `master`. A ring is an `IllegalArgumentException` that names both: to turn two buses about, send first the lower one elsewhere.
- **`close()`** is for a bus that nobody needs. Its effects fade and its volume glides to 1, that of a silent one too, then sounds and buses that went into it go into its parent, looped ones too: stop first what shall end with it. Its name is free at once and its place among the 32 some 0.1 s later. Nothing new goes into it: `play`, `playFlat` and `parent` refuse it. `master`, `outside` and `flat` stay.

**What the walls answer, on a bus of its own**: near walls, echoes, the tail and the hum of a tunnel, all that a `SoundSpace` gives back, with a volume, effects and a line of `sound.report` for it alone:
```scala
sound.echoBus = new SoundBus("walls", parent = sound.outside)                         // sound.outside, if none is named
```
- It is an ordinary bus, and what comes onto it is for two ears already. At any time; another one is crossfaded, 20 ms; it stays if `sound.space` is replaced.
- **Echoes do not pass the buses of their sources**: no effect there touches them. But the volumes there count, up to `outside`: an engine whose bus is at half has echoes at half, and one that is muted has none. A pause fades all of it.
- **To hear the walls alone** do not mute the buses of the sources, or there is nothing to throw back. Mute `outside` and have them beside it: `sound.echoBus = new SoundBus("walls", parent = sound.master)`, `sound.outside.gain = 0`. An effect that makes silence on the bus of a source leaves its echoes too.
- **An equalizer that walls shall hear too stands in the voice**, not on its bus: walls get each voice for itself, and what stands in it is in both. For a computed voice of one output or two, 0.1 % of a core for each such voice:
```scala
final class EqualizedVoice(voice: SoundVoice, equalizer: Equalizer) extends SoundVoice(voice.controls, outputs = 2) {
  def write(row: Array[Double]): Unit = voice.write(row)
  def render(block: SoundBlock): Unit = {
    voice.render(block)
    equalizer.process(block.pascals(0), block.pascals(1))
  }
}
```

**An exposure that follows what is heard**, for who drives from an open road into a tunnel, where the same car is up to 16 dB louder and leans on the limiter: a slow `Compressor` that never lifts, over all the open world has. What is quieter than `fromDb` stays as it is, to the bit:
```scala
sound.outside.effects = ArraySeq(new Compressor(fromDb = -14, ratio = 20, byDb = 0, attack = 0.3, release = 2))
```
**An effect of yours** is a `SoundEffect`: `process(left, right)` changes 256 samples of each ear in place, by the rules of `render`. One that remembers for longer than 20 ms may go on, in `takeOver(leaving)`, with what the one of its class knows in whose place it comes.

## 6. Time
- `sound.next(0, head)` is **a pause**: what has a place fades and stands, `flat` plays on.
- `sound.next(dt, head, isCut = true)` with **another camera, another place, another world**: nothing has moved, and no tone bends. Without it a head that leaps while the loop stands is not noticed.
- **`dt` is time for who plays, in slow motion too**: things move slower, so the Doppler effect follows what is seen, and tones stay.
- A loop that stands still is waited for: places go on by their last speed for 200 ms, then all but `flat` fades.
- `sound.air = SoundAir(celsius = 20, humidity = 0.7)`: the speed of sound and how dull far things are. It is heard: a kilometre takes 5 dB at 1 kHz and 78 at 8.

## 7. The sound card and the threads
```scala signatures
new SoundDevice(sound, keepSeconds = 0, driver = "")
device.refusal: String | Null; device.queue: Double; device.gaps: Long; device.load: Double; device.last: SoundRecording; device.close(): Unit
```
| Thread | From, to | Does |
|---|---|---|
| `sound` | `new SoundDevice`, `close()` | mixes 256 samples, 5.3 ms, whenever the queue has room; `render`, `process` and `hear` of yours run here |
| `sound files` | the same | decodes streams |

- **No card, or it is pulled out: nothing is thrown.** Mixing goes on in silence, `device.refusal` says why in the words of SDL, and a card is looked for again, first after 0.25 s and then ever more rarely, 16 s at most. The default card of the system is followed by itself.
- **What waits for the card is lateness, 16 ms with a quiet processor**, and `device.queue` tells it in seconds. Where other programs, a collection of garbage or a `render` of yours make the thread late, more waits: 32 ms once short delays come one after another, before a long one does, for which a quarter of the cores at work may be enough, and up to 69 after a long one. After 20 s in which less would have done it gives back 5 ms a second. Nobody hears it grow or shrink, and no tone bends. There is nothing to set.
- **If the card has nothing to play all the same**, the sound falls to silence within 5 ms and rises again as fast, without a crack; `device.gaps` counts it. What the system loses behind the queue nobody here can mend: `sound.report` says how often, and a program that is given more of the processor than its neighbours, by `nice`, loses far less.
- `close()` fades in 20 ms, after what waits, and waits for both threads; the world may get another device then. One device or recording a world at a time.
- No `SoundDevice`: no thread, no SDL. `sound.next` may be called all the same, and clips end by its `dt`; a stream waits.
- **A game that uses SDL 3 itself** begins its own part first, on its main thread, and ends it after `close()`: here the part for sound alone is begun and ended, and SDL lets no two threads do it at once.

## 8. A test that hears
The same mixer without a card, by the clock of its samples, equal to the bit from run to run:
```scala
val siren = sound.play(tone, Pga3dPoint(-30, 1, 5), levelDb = 100, isLooped = true)
val heard = SoundRecording.of(sound, frames = 120, dt = 1.0 / 60) { (frame, dt) =>
  siren.place = Pga3dPoint(-30 + 0.5 * frame, 1, 5)
  sound.next(dt, still)
}
assert(heard.toneAt(0.2) > 470 && heard.toneAt(1.8) < 410)
```
`levelDb(from, to)`, `bandDb(6000, 16_000)` of what lies between two frequencies, `peak`, `writeWav(file)`, and `spectrogram()`, a picture. **A test of a whole game opens no card of anybody** with `new SoundDevice(sound, driver = "dummy")` or the variable `SDL_AUDIO_DRIVER=dummy`.

## 9. Something is wrong
| What | Look at |
|---|---|
| A thing is not heard | `sound.explain(bell)`: no device, a pause, its reach, a silent bus, too quiet, behind what, so many louder ones, its voice has failed |
| Nothing is heard | `device.refusal`, `sound.report`: what is heard by its level, the peak of each bus, faults |
| No shadow of a wall, or an echo too many | `acoustics/README.md`, 5 |
| It breaks off for a moment | `device.gaps` grows, and `sound.report` says how late the thread has come: the machine is busy, or `render` of yours waits or allocates; `device.load` over 0.5 |
| It crackles, and `device.gaps` stands | `sound.report`: the system itself took nothing for a while, 7 |
| All is late | `device.queue`: other programs take the processor, 7 |
| It is not as it should be | `new SoundDevice(sound, keepSeconds = 10)`, then `device.last.writeWav(file)` or its `spectrogram()` |
| Too quiet | `sound.fullScaleDb`, 2 |
| All swells and shrinks with each shot | the limiter: `sound.report` tells how much it takes; more `fullScaleDb`, or in a tunnel alone a slow `Compressor`, 5 |

## 10. The price
- **The mixer**: 1 % of a core of a desktop for 16 sources that are heard, 2 for 32, 3 for 48; `settings.heard`, 16 to 48, is the handle, one that is loud on one side takes a fifth more than another, and what `render` of yours costs comes on top: once a block for each voice, and up to 64 times more in a block when voices come in from afar, for what is on its way.
- **`next`**: 0.3 ms for 10 000 sources that all move, and next to nothing for a hundred. The loudest at the ears are heard, and one that is gives way only to one 3 dB louder, so add thousands and choose none by hand.
- **Memory**: half a megabyte for a source that is heard with `reach` up to 900 m, 8 MB for 10 km. Give a large `reach` to thunder only.
- **Not for each frame**: `playFlat` of a stream, 2 ms; `sound.air = …`, 0.5 ms; the first `play` of a clip that was not read from a file, 4 ms for a minute of it.
- No garbage, in `next` and on its threads.

## 11. What may be replaced
**`sound.space`**, how a sound gets from its direction to two ears: a `SoundSpace`, `hear(block)`, and if it likes `answer(listener)`, once a block, for what the place itself gives back. `TwoSpeakers`, the usual one, shares it between left and right with equal power: 11 dB between the ears for what is fully aside, no before and behind, no walls. `AcousticWorld` of `prostor-acoustics` is a measured head, shadows of houses and echoes.
Not here: more than two speakers, MP3 but by a `SoundDecoder` of yours, 4.
