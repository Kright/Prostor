# prostor-voices: how it is made

For who changes the module; how to use it is in `README.md`. The bricks, `PulseTrain`, `Resonator`, `NoiseBand`, `Silencer`, are of `prostor-sound`: `sound/DESIGN.md`, 8.
**A module of its own**: a mixer knows no car, as a scene knows none, and who has recordings of their own takes `sound` without this. Which gear is in, revolutions and the cut of a limiter are of the physics of a game and not here.

## 1. A value, a voice, a machine
| | Whose | What |
|---|---|---|
| `EngineSound`, `TyreSound`, … | anybody's | immutable numbers, checked as they are made: what a voice is given cannot be wrong |
| `EngineVoice`, `TyreVoice`, … | the loop's | what changes each frame, brought within its bounds by `write`: a filter that has eaten a `NaN` is deaf for good |
| `EngineMachine`, `TyreMachine`, … | the mixer's | the filters and trains of one value; made on the loop, handed over once |

**Another value is another machine**, and `MachineChange` goes from one to the next: the new one takes the angles of the shaft and the pushes under way, `goOnFrom`, runs 4 blocks unheard until its hollows ring, and in 4 more the two are crossfaded, 43 ms in all. To glide each number instead would need a way for each, and cylinders have none.
- **Two run at most.** A slider that is dragged makes a value each frame: the newest waits in one field, and one that was overtaken is never asked for a sample, so it costs the mixer nothing and the loop its making. Of 60 values a second some 20 are heard.
- So a voice costs twice its price while it changes, and no more.

## 2. A level is what is heard
The gain of three ducts with any cylinders, rings and noises has no formula, so `EngineSound` and `PropellerSound` are measured: a quarter of a second at the limit under full load, on the thread that makes the value, never on that of the mixer. 1.9 ms for four cylinders, 2.5 for eight, up to 60 for the first one of a program.
It is kept in the value itself. The levels hold within 0.7 dB, for one cylinder to eight. A tyre and a wind need no measure: their noises have a mean square of 1 and their squeal a formula; what the silencer takes, 2 dB of rolling and rubbing, is told and not made good.

## 3. Firings that are told
`fired(cylinder, share)` goes into `PulseShares` of `sound`: 8 places for each cylinder, written by the loop, read by the mixer, with no lock. The voice does not know when a firing was: a frame brings a whole bundle of them, some blocks late, and to play them at their times would need a delay as long as the worst frame.
- **When is by the angle of the voice, how strong is by the queue of the cylinder**, so the order holds and the distances are even, whatever came late or ten at once.
- None there: the push draws its own unevenness, as if nobody told any. A frame that is late is so no gap.
- The two angles drift apart by some firings. More than 8 of a cylinder that wait, 0.16 s at 6000 in a minute, and the oldest are passed over, so it is never later than that.
- The exhaust and the knock go by them; the intake and the strokes of the pistons do not, for a cylinder that does not burn breathes as before.

## 4. An engine
- **Cylinders are unlike by their strength, and hardly by their place.** With alike pushes at even distances an engine was an organ: nothing below its firings and nothing between their harmonics. Strengths that differ by 20 % are the growl.
  Places off by about a hundredth of a round are not: 1.8 ms at idle, so the overtones of one firing do not meet those of the next, and no revolutions are heard, only a rasp. A quarter of a hundredth is enough.
  The measure is how like the 80 ms after a firing are to those after the one before, by the curve A: 1 is an organ. At full throttle from 1000 to 7000 turns it was −0.23 to 0.25 and is 0.70 to 0.94. What lies at odd orders is 9 to 16 dB under the firings, at half ones 15 to 20.
- **Pipes of unequal length are a time and no angle**: `later` of a `PulseTrain`, seconds × the rounds a second, taken as each push begins. By 560 m/s, sound in a gas of 500 °C, for all of the pipe; that of the intake by 340. The strokes under it are as late, or their tone and that of the blows would part.
  Of four cylinders with every second pipe 0.5 m longer the third order lies 14.6, 8.5 and 1.0 dB under the second at 2000, 4000 and 7000 turns, as |sin| and |cos| of half the angle say, to 0.1 dB. Places off by as much are another thing: a fixed angle, loudest at an idle. The named engines have none, for by 4 cm, as in a good header, the same tone lies 37 to 24 dB under it.
- **A low tone needs pushes of its own.** Hollows that ring have none below the lowest of them, 82 Hz, and an idle fires at 28: its second and third harmonics were 5 and 3 dB over it, a rattle. A second train, each push as long as a stroke, through a low-pass at 25 Hz puts them 15 dB under it: `hum`.
  It comes 0.52 of the way to the next firing after the sharp one: at the same place the two cancel, and at 2000 turns the second harmonic was 5 dB over the tone.
- **The V of eight** fires evenly, so its burble is in strengths: of the cylinders of one bank, whose pipe is nearer, stronger by a half. Orders 1.5 and 2.5 lie 8 to 20 dB under its fourth. With `hum` 1 it was 8 dB louder at an idle than the others.
- **A diesel** has no throttle, `closed = 0.6`, and knocks: at an idle its block is 2 dB under its exhaust, that of a petrol engine 47.
- **The body that is shaken** is an output of its own and no part of the block: it lies under the seats, so 1/r alone makes it 16 dB softer for a camera behind the car than in the seat, and `reach` ends it. A train of the firings, unlike by 0.7 to 1.2, through three rings of 36, 68 and 110 Hz and a silencer at 120.
  **Its sign is not free**: as the firings came it took 0.7 dB from the low tone of the exhaust, the other way round it adds as much. In the seat 0.9 dB at 63 Hz and 0.7 at 125 by 66 dB, 1.5 and 1.1 by 70; 68 is taken. It lies 12 dB under all the rest in its strongest third of an octave on the median, and over it for a tenth of the time, at the half orders, where the exhaust has little.
- **The sides of the exhaust**, `Directivity.pipe`: nothing below, 10 dB above 1500 Hz, where a wave is as long as a pipe of 7 cm is round. For who stands aside its 1 to 8 kHz are 2 dB softer as the car comes and passes, of all the car 0.1 to 0.2; an idle loses 2 above 1 kHz, there and in the seat.
  With 2 dB of the lows taken too the idle in the seat was 1.8 dB softer; with 12 dB from 800 Hz on its highs lost 3.6, and what hisses lay only 15 dB under them.
- **What a street answers to the seat**, `echoDb`, 6 in `drift`, chosen between what is known of engines, 0 to 5 dB softer in an open seat than outside, and of tyres, 8 to 16. The street of the gate comes 9 to 11 dB under the car itself, 15 to 17 without; the open square 24 under, 30 without.
  In a tunnel, 12 m wide, what comes back is 2 to 7 dB over the car itself, and all of it 3.5 dB louder than without; the limiter does nothing. From 9 to 12 dB what comes back no longer grows by all of it: the slow `Compressor` holds it.
- **What hisses is not always what one hears hissing.** It was taken for the exhaust. But the wheels that spin rubbed as soon as the pedal went down: from 5 to 16 kHz, by the curve A, their rubbing had −42 dB and their rolling −48, all the noise of the engine −51, the squeal −65.
  The engine needed its silencers and no more: its noise lies 13 to 18 dB under its tones, and less of it makes an organ.

## 5. Gears
- **Two pairs of wheels are heard, the one that is pressed in the gearbox and that of the axle.** Each is a tone of its teeth with two overtones and swells with each turn of its shaft, for no wheel is quite round: tones beside the main one, a turn apart.
- **By the shaft behind the gearbox, not by the engine**: the axle is heard in each gear, a wheel that is not in the way of the force is not, and a clutch that is pressed changes no tone.
- Its strength goes by the load and by the revolutions, 6 dB for twice of either. The law for the revolutions is chosen, not measured; what a gear of steel does by the load is near to it.
- A change of gear is a fade out and one in, 21 ms each: two pairs at once are never pressed.
- **How loud**: in `drift`, in the seat, the strongest third of an octave of the whine lies 10 dB under all the rest there on the median, and 4 under it for a tenth of the time. A tone is heard from about 4 to 6 under; at 6 dB less it was never heard. Behind the car it always lies deeper than 6.

## 6. A tyre, a wind, a propeller
- **A squeal is a bundle of tones and no tone**: three a sixteenth apart beat some fifty times a second, a rasp; one with strong overtones was a horn. Its overtones are 17 dB under it. A tyre squeals first and rubs later, by the power 1.5 of its slip.
- **Along and across are one slip.** Whether a wheel that spins squeals otherwise than one that slides sideways is not known here, neither by a measurement nor by an ear: two inputs would promise it. Who finds it out adds them.
- Temperature and wear are one number, `tone`, for the same reason: no law of them is known here.
- Rolling goes by the octaves of CNOSSOS, the method of the EU for noise maps: 13 dB less at 4 kHz than at 1, 23 at 8, and by 9 dB for twice the speed.
- A knock is as long as the way to the next stone up to 11 cm, the foot of a tyre, and no longer: seams 5 m apart were swells and no knocks.
- The wind is two noises, for one alone sits in the middle of the head.
- The slap of a propeller goes by the fifth power of the speed of its tips and gets shorter with it.

## 7. What it costs
At 48 kHz, of a core, and µs for a block of 5.3 ms: an engine of four 0.75 %, 40; of eight 1.02 %, 55; a diesel 0.86 %, 46; an exhaust alone 0.36 %, 19; a tyre 0.55 %, 30; gears 0.33 %, 18; the wind 0.17 %, 9; a propeller 0.19 %, 10. Beside others on all cores half as much more. `VoicesSpeedSuite` tells them.

## 8. Weighed and left
| What | Why not |
|---|---|
| a trait "sound of a vehicle" over all of them | they share no input; `VoiceSources` takes any voice |
| a number that may change in the machine, without another one | a ring, a cylinder, a noise: each needs its own way without a click |
| the levels measured in the mixer | 2 ms of a block of 5 |
| a file format | `text` and `changedBy` are one, a line for a number |
| a class for a gearbox | each game has its own; `Gearbox` of `examples/drift` is there to be copied |
