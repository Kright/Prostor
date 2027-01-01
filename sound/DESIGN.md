# prostor-sound: how it is made

For who changes the module; how to use it is in `README.md`. A head and walls stand on it, `acoustics/DESIGN.md`.
Measured on a Ryzen 9 5950X beside other load, medians, 2026-12-28; `SoundSpeedSuite` tells them anew.

## 1. Whose is what
Packages: the module's own has all that a game names; `mixing` is the mixer, `files` reads and writes, `device` is SDL. Pga3d and `prostor-natives` are all it stands on.

- **The loop** has `SoundWorld`, `PlacedSounds`, `FlatSounds`, `SoundBuses`, `VoiceChooser`. `next` ranks, gives slots and copies numbers into a `SoundTable`: 64 slots for sources, 48 that are heard and 16 that fade, and 32 for flat sounds.
- **The mixer**, `SoundMixer` with its tracks, makes blocks of 256 samples of what the newest table says. It knows no thread and no clock: `SoundDevice` and `SoundRecording` call it, so what a test hears is what a card gets.
- **Between them lies `SoundTables`**: three tables, one written, one read, one ready, exchanged by one atomic number, so nobody waits. A table may be passed over, so what must not be missed, a cut, a jump, a new run of a slot, is a count and not a flag.
  A slot is used anew only after the mixer has told, by a number of its own, that its sound has faded.
- **Threads of its own are an exception**, `docs/decisions.md`, 4: a card waits for no frame.

**A block, 5.3 ms, is the grain of everything**: controls, places, gains and fades are known at its ends and go evenly between.

## 2. Time
- A table bears the moment it was true at, by the clock of the machine. The loop pulls its time to the clock by 2 % a frame, the mixer by 1 % a block: frames come early and late, and taken as they come each would bend all tones.
- Between frames places go on by their last change. What the next frame corrects is not a step but an error that decays, a third is left after 30 ms: `Motion`.
- **Speed is known from the second frame of a source**, so the first table of a new source stands still, and the second is a crossfade if it moves. The same for the head.
- After 200 ms without a frame all that has a place fades, 4 blocks. In a pause the same.
- Controls of a voice go to the newest row within two blocks.

## 3. Doppler
**A delay and no pitch.** A voice writes into a ring, `DelayRing`, at 48 kHz and by its own time; the listener reads it `distance / c` later. The place of the source at the end of each block is kept beside the samples, and the delay is that from where it was when it sent what is heard now: three steps of Newton
from the delay of the block before. Tone, lateness and the bearing of a fast plane come out of that alone; the tone is within 0.02 % of the formula from 15 to 80 m/s and 30 to 144 frames a second.

- **The ring is as long as `reach`**, a power of two: 929 m in 512 KB, 10 km in 8 MB. A ring of 12 kHz for far ones, 1.4 MB, was left: another path for thunder alone. `RingPool` keeps those that are free by their size.
- A source that comes in from the middle of its sound has an empty ring: its voice is rendered 32 blocks at a time until there is as much as its delay, with the controls of now. That for a clip, which is copied; computed voices share 64 late blocks in each: 32 of them from 200 m away took 1024 in one, and a gap. So they come in up to 0.3 s later.
- A source that joins a voice in the middle of its sound has a ring without a past. What goes into it rises over four blocks, or the ear hears a wave that begins at its height.
- **A jump** is a speed over 340 m/s or another by 100 m/s than a frame before, `isCarried` that changes, a cut, or a read that would go slower than a fourth or faster than four times: then `SoundPath` before fades while another rises, 21 ms. A source has two paths and no more: the next jump waits for the first.
- **Reading between samples**, `SincReader`: 8 taps, 2048 phases, the nearest taken, a window of Kaiser with β 7, cut at 0.9. The worst false tone against the right one, at 1, 8, 12, 16 kHz: −81, −71, −68, −38 dB, for 0.2 dB less at 12 kHz and 1.2 at 16.
  β 5 without a cut: −65, −57, −54, −34. Linear −27 and cubic −35 at 8 kHz.
- A tone of 8 kHz that comes at 30 m/s has beside it, 188 Hz away, −58 dB: not of the reading but of the filter of the air, whose cut changes once a block. It is masked by its tone; smaller steps are the way if it is ever heard.

## 4. Loudness
- Pressure in pascals. `fullScaleDb` is a sine whose peak is 1. `TwoSpeakers` shares the power, so a source ahead has 3 dB less in each ear.
- 1/r from `radius` on, and within the last fifth of `reach` evenly to nothing, so that nobody hears the end.
- **Air**: one low-pass of the second order a source, cut where ISO 9613-1 has taken 6 dB at that distance, from a table by the root of the distance. Within 3 dB of the norm where the air takes up to 20; farther it takes less, 29 for 50.
- **`TwoSpeakers`**: width 0.85, 11 dB between the ears for what is fully aside. All in one ear is unpleasant in headphones and not true of a head.
- **Limiter**: a sliding least of the gain needed, 144 samples ahead, and its mean over as many: a slope that ends at the peak. In whole numbers, so that after hours the sum is still exact and what is below the ceiling comes out to the bit. The ceiling is −1 dB, for a card goes higher between two samples. Always there, for a crackle at full scale hurts.

- **Louder on one side**, `Directivity`, `SideFilter`: a low-pass of the first order and what it leaves, each by a gain that goes evenly through the block. So nothing steps when a thing faces about at once, 1.25 of the bend of a clean tone where 2.5 is a click, and where both gains are 1 the bits are those that came.
  By the cosine, in decibels: beside a thing is half of what is behind it. Within `radius` it goes to nothing, for in the middle all is heard. The side is told by the frame with its turn a second, as places are, and the angle is reckoned once a block, from where the thing was when it sent what is heard; which side it turned then is not kept, that is told of now: a car that spins 100 m away is 0.3 s ahead of its sound.
  4 to 6 µs a block for five of them, a fifth of the price of a source.
- **What walls get of it is another sound**, `SpaceBlock.around`: the mean of its power over a ball, lows and highs apart, out of the same loop. With what the listener hears an echo of a horn that is turned away would be 12 dB too quiet, and it swelled as the horn turned. The rays do not know the side: a wall behind a horn and one before it answer alike.
- **`echoDb` goes beside it as a number**, `SpaceBlock.echoGain`, and not into its samples: who listens hears the same to the bit, and a space without walls has nothing to do with it. It is of the source and not of its bus, for the cars of others are in that too.
- The choice of who is heard takes the louder of lows and highs, for nobody knows what a voice has more of.

- **A space may ring**: after the end of a sound, and as a pause begins, its paths go on for two blocks of silence, `SpaceBlock.ringBlocks`. To two speakers they add nothing.
- **A space may answer**, `SoundSpace.answer`, once a block after all sounds and as long as nothing is paused, onto `SoundWorld.echoBus`. For it a `SpaceBlock` has the place in the world, `around` and the gain of the buses up to `outside`, for what comes back passes none of them, but for those that the bus of the echoes lies under itself: they would count twice; `SpaceListener` has the head, whether the view was cut, how far a pause has faded all, and whether it is a recording, which has to be the same from run to run.
- **The bus of the answers is of the `SoundWorld` and not of a space**: buses are, any space has it for nothing, and it outlives the space. The trait knows nothing of it: the arrays of `SpaceListener` are those of another bus, so without one named the bits are the same. While it changes, and only then, the answer is made beside the buses and shared out, `EchoTrack`. It costs 0.8 µs a block, as any bus.
  **One, and not a second for near walls**, which would cost 0.8 µs more. A wall is an image up to 25 m and an echo from 40 on, so with two volumes it would get louder or softer on its way from one to the other, and how many are images hangs on `quality`; every space would have to know what near is; and sounds are sent to both at once, with one gain, which could not be right for buses under two parents.

- **A change of effects is found by identity, and what lies between by place**, `EffectChain`: what is in the old list and in the new one, in the same order, stands; the row that goes between two of those and the row that comes in the same gap get one input each and are crossfaded, however many there are. One after another, as it was, both were half there: two that double what they get made 2.25 of it in the middle, now 2.
  Pairs by place in the list, each crossfaded for itself, would put an equalizer against a compressor once one more stands before it.
- **A new compressor is too loud by itself**: it begins at −120 dB, and with an attack of 10 ms it presses nothing until the crossfade is over. In place of its like, 12 dB of make-up, it lifted a tone by 5.6 dB, and side by side still by 5.5. Hence `SoundEffect.takeOver`, by which the second of a class gets the second that leaves: now 0.01. One that comes where there was none is still that loud for its first 60 ms.
- **While a row replaces another the next list waits**, 21 ms at most, and those between are passed over. So there are never more than two rows, and a knob that is dragged costs one chain more.
- **A new order cannot be crossfaded**: an instance has one memory and would have to hear two inputs. Changed at once it was a step, 293 times the bend of the tone for a compressor and an equalizer. So what has moved falls and comes again, 1.02; in between the chain is without it.
- **A bus goes elsewhere by being heard in both for 21 ms**, `BusTracks`. The order in which buses are made is found anew then, over the old ways and the new: a bus comes after all that go into it. Two that turn about in one frame would be a ring for that time, so the lower one waits; one of those that wait can always begin, the one whose new way up is told and done already. What walls get of its sounds takes the gains of the new way within a block.
- **A bus is closed by becoming nothing**: no effects, gain 1. Then to go through it or past it is the same but for the last bit, and all that went into it, sources, buses, echoes, a crossfade that is under way, goes past it in one table, by `heard`, with no fade of its own. The mixer tells when it is so, `busesDone`; only then the loop gives its index away, with a new run, as slots of sounds are. A gain from 0 takes 20 blocks.
  Rejected: to refuse `close` while something plays into it, for a looped engine would have to be stopped for a knob of a desk; to stop what plays, for the same.
- **Effects of a bus in what walls answer: no.** Walls get voices one by one, an effect remembers what it has heard, so each way of a sound would have a chain of its own: 3 µs a block for an equalizer of one band, 8 for five, beside the 3 that a source costs at all. With 48 sources 140 to 380 µs, where the whole mixer takes 143; and up to 128 instances of each effect, which the caller would have to make at each turn of a knob. A compressor would be wrong even then, for it goes by the level of the sum.
  One chain for each place that echoes, three, is 18 to 45 µs, but the space would have to know buses, a chain would go from one car to another with its place, and the sum there is as loud as a metre away, so a compressor would press by that. What is linear may stand in the voice, `README.md`, 5: there both get it.

## 5. Who is heard
The power at the ears by distance, the end of `reach`, air and `gain` for each voice, the sum over its sources; the strongest `heard` by a heap in one pass. One that is heard counts as 3 dB louder, or two of one level change places each frame. What is 100 dB under the full output is not mixed.
A space writes into the source what share of its power gets past walls, `passing`, and behind what it is; the choice counts it. Nobody looks at one that is not heard, so its share goes back to 1 in 5 s and it is offered again: else a car once hidden would be so for good.
A clip that is not mixed goes on by counting, and comes in where it would be. A voice gets slots for all its sources or waits, for one that joins later is not where the others are. 10 000 that move: 0.25 to 0.29 ms, the setting of their places in it. Nothing is sorted and nothing allocated.

**A flat sound is counted in samples**, `FlatSound.age`, by the mixer while it has a slot and by the loop while it has none: so it goes on with another mixer from where it was, and `heardSeconds` is that number. Held, `FlatTrack` fades it by the `share` that `stop` uses and then takes nothing more; it keeps its slot. A stream of another rate comes round between two samples, so the length of its round is no whole number: `RateChanger.round`, by the first time round.

## 6. The card
- **SDL 3, push and no callback**: with one SDL would call into Java from the thread of its driver, and a collection stops it there. A stream of SDL takes our blocks and gives the card its rate and channels.
- **The queue holds a period of the card and a reserve**, `SoundReserve`: two blocks, 16 ms in all; five, once the thread has been 1 ms late six times within about a second; `1 + 1.5 × delay` in blocks after a longer one, twelve at most, 69 ms; back by a block a second after 20 s in which less would have done.
  A delay is what passes between two looks at the queue beyond the pause asked for, or what the card has taken beyond its period: so a collection, a slow block of ours and a card that takes more at once than it has said count as well. We ask for a period of 256 samples and take what is given.
  **Short delays come before long ones.** With a quiet processor the thread is hardly ever 1 ms late, once in 20 s, with a quarter of the cores at work twice a second by the median, and seven times where 2 to 12 threads share each core: that is seen soon, the leap to 20 or 70 ms by nothing.
- **It grows and shrinks by whole blocks that are mixed sooner or later**, so the samples go on as they were. Their time is when they will be heard, `now` and what waits before them: by `now` alone a reserve that grew by three blocks bent a tone of 1095 Hz at 30 m/s by 6 Hz for half a second, and now by none.
- **A queue that runs dry falls to silence**, `QueueEnd`: behind the last block waits a block that is it turned about its last sample, falling; the next block is written over it, or, if the card has begun with it, comes after it and rises. So it costs no lateness. Fading the last block itself would: a block sooner each time. SDL reads our memory only as the card takes it, `SDL_PutAudioStreamDataNoCopy`, and the lock of its stream keeps the two apart. Over 6 kHz a tone of 200 Hz that breaks off has 60 dB less than with a step, a noise as much.
- The device is opened with a full queue, or the first blocks have a gap.
- **Lost**: SDL moves to another default card itself. What takes nothing for a second is closed and opened again; a pause between tries doubles from 0.25 to 16 s, while the mixer goes on by the clock, so clips end.
- The subsystem alone is begun and ended; no signal handlers, for Ctrl+C is Java's. SDL counts who has it by a plain number, so `SdlSpeaker` has a lock around it: without one `SoundDevice.names` beside a device that opened ended the JVM. The hint for a driver is taken back at once, or a later device would be silent too.
- A card of the settings that is not there: the usual one, for silence helps nobody. It is not looked for again until a card is opened anew.
- **No higher priority**, tried on Linux 7 with 384 busy threads on 32, 20 s each. The most that a thread was late: 5 to 75 ms as it is; 6 to 79 with a nice value of −11, which `rtkit` gives; 6 to 60 with a slice of 0.1 ms by `sched_setattr`; 0 in real time by `rtkit`. The last would end all of it, and is not taken: who runs 200 ms without a rest in real time is killed by the kernel, the whole program with it, and a `render` that is not ours may.
  `SDL_SetCurrentThreadPriority` asks a portal of the desktop first, as PipeWire does, and fails with it. A portal of version 1.20 wants a handle of the process that `dbus-daemon` gives from 1.15.8 on: where it stands beside an older one, as on Linux Mint 22.2, it refuses every program outside a sandbox, "pidns required", though `rtkit` itself may answer.
  Mixing in the callback of SDL gains nothing: its thread has no more rights than ours, and a collection stops it with the card waiting.
- **Behind our queue stand threads that are not ours**: on PipeWire the loop of SDL, never in real time, and the data loop of the library, in real time only if the same portal or `rtkit` allows it. That serves 15 processes of a user at most, and a browser takes one for each tab with sound: with those full it refuses everybody. What real time for that loop is worth here is therefore not measured. To pass the portal by, PipeWire has `rtportal.enabled = false` for its `module-rt`, read from a file of settings alone, in the directory of `PIPEWIRE_CONFIG_DIR` if there is one; SDL has no hint for it. When they are late the system plays a hole, with a step, though our queue is full, and no queue of ours mends that. 384 busy threads of the same nice value, 13 s, two streams, 0 or 1 gap of ours:
  | | lost, ms | in pieces |
  |---|---|---|
  | period 256 | 240 and 460, two runs | 16 and 35 |
  | period 1024, 16 ms later for everybody | 48 | 3 |
  | the driver `pulseaudio` of SDL, 256 and 1024 | 1290, 295 | 44, 13 |

  64 threads: 53 ms in 5. With a quarter of the cores at work, or 64 threads of nice 10 beside a program of nice 0: at most one. `SoundMixer.stops` counts them roughly, by looks at which two periods had gone by and nothing was taken; `sound.report` says it. The period is still 256: a longer one is a delay for all, and opening the card anew is a gap.
  **On Windows nothing is tried**: there `Thread.MAX_PRIORITY` does work and SDL's time critical goes higher, both without rights, and what they are worth is to be measured by how late the thread wakes under load. The period there is the one nearest to ours that the driver allows, by `IAudioClient3`, else 10 ms.
- The thread: 1.6 % of a core for 32 sources that move, 0.8 and 2.6 for 16 and 48; no byte allocated in 1000 blocks and the frames beside them, `SoundAllocationSuite`.

## 7. What fails stands alone
A voice, an effect, a space that throws or makes `nan` is left out for 188 blocks, a second, and asked again; the buses are looked through after a space that is not ours. The words lie in a volatile field that `explain` and `report` read. A block with `nan` never reaches the bus: a filter that has eaten one is deaf for good. A place or a gain that is no number silences its source or its bus for that time. What the loop itself calls, `write`, throws to the loop.

## 8. Bricks of voices
- **`Resonator` and `NoiseBand` are the `StateFilter` of the effects**, one sample at a time: its state is of integrals, so a tone may glide without a click. As a band-pass it lets of white noise `a2 · damping` through, by the mean square and exactly, and from that `NoiseBand` knows how much louder to be. It forgets what is under −500 dB, `Samples.orSilence`: numbers under 1e-38 take a hundred times as long on some processors, and an engine that is off would cost more than one that runs.
- **A `PulseTrain` counts each push from its own beginning** and not all of them by one angle: so a push that is late or long goes on into the next round, and what is uneven, its width and its rise are taken once a push, never in the middle of it: the flow would step, and the difference of a step is a click.
  What it gives is a flow and no pressure. The difference is taken by who knows by what a flow is multiplied: the air that is drawn past a throttle or a noise that rides on it.
- **A noise needs a `Silencer`.** The skirts of a `NoiseBand` lose 6 dB an octave while its octaves grow twice as wide, so from the middle of its band upwards it hardly ends. In `drift` 8 to 10 kHz was as loud as 5, and a head lifts just that by 9 dB. No tone folded back at 24 kHz, and the echoes had no part in it.
  A noise that moves a tone is worse: one at 2.5 Hz that let the squeal swell laid a floor 40 dB under it up to 20 kHz, and through a `Silencer` at 30 Hz 90.
- **Shares of a `PulseTrain` that somebody knows**, `PulseShares`, are taken by the place of the push and in their order, never by their time: what is told by the loop is some blocks old. Eight places each, with no lock; why so is in `voices/DESIGN.md`, 3.
- Whole machines of them are `prostor-voices`, and what was found by ear and by numbers on engines and tyres is in `voices/DESIGN.md`.

## 9. Files
WAV is read here, 8 to 32 bits, floats of 32 and 64; OGG by `stb_vorbis` of LWJGL. **One changed byte made it read outside of its memory and ended the JVM**, so `OggPages` compares the sum of each page first; against a file made to do harm that is no help. The memory of its decoder is of `Arena.ofAuto`: a clip or a stream has nothing to close, and what a game forgets goes with the garbage.
Another rate is changed as the file is read, `RateChanger`, a windowed sinc of 32 taps, never while it plays. No MP3: `stb`, which is here for Vorbis, has none; a program that has a decoder gives it as a `SoundDecoder`, the way of our own two.
A stream has 1.4 s in its ring, and its thread looks each 50 ms: a disk that sleeps is heard by nobody, for the file is in memory.
**A decoder is closed by who read it last**, never by the loop while a thread may be in it: at the end or after a fault at once, one that was stopped at the next look of that thread, and by `next` or the end of the device where nobody decodes. One lock less, and no frame waits for a slow read.

## 10. Weighed and left
| What | Why not |
|---|---|
| JavaSound | no word when a card goes, no say in the period |
| OpenAL Soft | LGPL; its Doppler is a pitch without lateness |
| miniaudio | its binding would be ours, and LWJGL has SDL |
| a voice as a function `time => sample` | no state, no outputs, a call for each sample |
| `speed` as an argument of a source | two truths: at a wrong one the tone does not fit the picture |
| a process of its own | safe from a crash in native code, which here ends the program; dearer to build |
| FMOD, Wwise | closed |
| `dt` in game time | a slow motion would lower all tones by the factor, and engines growl |

### What the queue is worth
Our queue alone, the holes of the system above not counted. Streams on a real card, made silent behind the mixer, beside busy threads of the same nice value, 32 threads, PipeWire, a period of 256, one run each. Before is 2 blocks, one more after a gap, 4 at most.
| | dry in 30 s, a stream | queue, mean ms |
|---|---|---|
| a quarter of the cores at other work, two streams, 40 s | 0, before 0.4 | 30, before 17 |
| 64 threads of 2 programs, three streams | 0, before 1.0 | 47, before 21 |
| 384 threads of 8 programs, three streams | 0.3, before 2.7 | 53, before 21 |

By records of when a thread woke, the same for each rule; under load 47 of them, 17 minutes in all, fresh is each from its start and steady all in one; light, 8 minutes, is a quarter of the cores at other work. In 30 s, and in ms over the period:
| Reserve in blocks | dry, fresh | dry, steady | mean ms | dry, light | mean ms, light | quiet |
|---|---|---|---|---|---|---|
| 2, to 4 after gaps | 1.14 | 0.51 | 21 | 0.08 | 15 | 11 |
| 4 always | 0.51 | 0.45 | 21 | 0 | 21 | 21 |
| 6 always | 0.24 | 0.24 | 32 | 0 | 32 | 32 |
| 4 to 12 by the longest delay | 0.33 | 0.18 | 34 | 0 | 23 | 21 |
| 2 to 12 by the longest delay | 0.42 | 0.21 | 34 | 0.08 | 19 | 11 |
| **2, 5 by six short ones, to 12 by the longest** | 0.27 | 0.12 | 37 | 0 | 27 | 11 |
| the same, by three or by ten short ones | 0.27, 0.30 | 0.12, 0.15 | 37, 36 | 0, 0 | 28, 25 | 11 |

With 60 s before it gives back 0.09 for 0.12 and 48 ms for 37; 16 blocks at most gave none less for 4 ms more. What is left are leaps of 40 to 80 ms that nothing tells beforehand: 10 blocks always, 53 ms at rest too, would still have 0.09.

**Not measured**: from the call to the ear by a microphone; Windows and weak machines; a card that is pulled out by hand.
