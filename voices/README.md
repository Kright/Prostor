# prostor-voices

Engines, gears, tyres, propellers and the wind at a head, computed while they play: no recording, and every number of their sound is yours to change, in a running game too.
It is optional and stands on [`prostor-sound`](../sound/README.md) alone, which has the world, the sources and the card. How it is made: `DESIGN.md`. Hear it: `sbt drift/run`, `sbt islands/run`.

## 1. A car
```scala
val car = new CarSources(sound, EngineSound.six)
```
And in the loop, each frame, before `next` of the world:
```scala
car.engine.rpm = 1000 + 5500 * (speed / 14 % 1)
car.engine.throttle = pedal
car.engine.load = pedal
for (tyre <- car.tyres) tyre.rolling = speed
car.gears.gear = 1 + (speed / 14).toInt
car.gears.rpm = speed * 120
car.gears.load = pedal
car.follow(pose)
```
`speed` is in m/s; the first line is a gearbox for who has none, a gear for each 50 km/h; who tells `car.gears` nothing hears no gears. `pose` is the `Pga3dMotor` of the car: x to its left, y up, z ahead, its origin on the ground in the middle.
```scala signatures
new CarSources(world, engineSound = EngineSound.four, tyreSound = TyreSound(), gearSound = GearSound.road, …)            // …: where bonnet, exhaust, gearbox, floor and wheels are, pipeSides, a seed, three buses
car.engine: EngineVoice; car.tyres: ArraySeq[TyreVoice]; car.tyre: TyreSound; car.gears: GearVoice; car.pipe: Directivity
car.follow(pose, isCarried = false, tyreEchoDb = 0): Unit; car.stop(): Unit
```
- **Who rides in the car, or looks from a camera that goes with it**, says `car.follow(pose, isCarried = true)`: else each turn of the camera bends the tone of the engine.
- **In the seat of an open car the tyres are some 16 dB softer than outside**, for its sills are between, and walls hear them from outside: turn the bus of the tyres down, `tyres.gain = SoundLevel.gain(-16)`, and say `car.follow(pose, isCarried = true, tyreEchoDb = 16)`. So a street, a fence and a tunnel answer. The engine wants nothing: what its body hides, its intake and the floor make good.
- **How loud**: as a real car outside of it. The tyres, 82 dB(A) at 7.5 m and 100 km/h, are those of [CNOSSOS-EU](https://eur-lex.europa.eu/eli/dir_del/2021/1226/oj), the noise maps of the EU; the engine under full throttle, 71 at 50 km/h, is at the limits of [UN R51](https://unece.org/transport/vehicle-regulations) for a sports car. For the squeal no measurement was found. The wind: 5.
- **The exhaust is loud behind the car**: ahead of it its highs are softer by up to 10 dB, its lows as loud. `car.pipe = Directivity(lowDb = -3, highDb = -15)` for more, `Directivity.none` for as loud on all sides.
- **Two cars of one sound want two seeds**, `seed = 1`, `seed = 2`, or side by side they are one.
- All that a voice is told may be anything: what is out of its range, and `NaN`, is taken for the nearest that can be.

## 2. An engine
```scala signatures
new EngineVoice(first = EngineSound.four, seed = 0)
engine.rpm: Double; engine.throttle = 0.0; engine.load = 0.0; engine.fired(cylinder: Int, share: Double): Unit
engine.sound: EngineSound
```
`throttle` opens the intake, `load` is what is burnt: 0 while a limiter cuts, or down a hill. **What the revolutions are the game knows**, by its gears and its physics; no voice has any. Under 30 in a minute an engine stands and is silent.

**`EngineSound` is all of how it sounds**: `EngineSound.four`, `six`, `eight` with the burble of a V, `diesel`, or your own:
```scala
val mine = EngineSound(
  firings = EngineSound.inOrder(1, 2, 4, 5, 3),
  exhaust = DuctSound.exhaust.copy(levelDb = 104, silencer = 3000),
  idleRpm = 900, limitRpm = 8200)
engine.sound = mine
```
| To have it | change |
|---|---|
| louder, softer | `exhaust.levelDb`, `intake.levelDb`, `block.levelDb`: **decibels a metre away, at the limit, under full load**, whatever else you change |
| higher, lower | `firings`: how many cylinders fire in two turns, and when; as angles, each divided by 4π |
| growling, burbling | `exhaust.strengths` further from each other, or `firings` a little off their even places; alike they buzz as an organ |
| the beat of a boxer, of a header with pipes of unequal length | `exhaust.pipes`, metres for each cylinder: `pipes = ArraySeq(0.4, 0.9)` lets every second firing come 0.9 ms late, at any revolutions, so it is heard most as the engine turns fast; a header of a road car differs by centimetres, which nobody hears |
| duller, sharper | `exhaust.silencer` in hertz; `attack`, a shorter one is sharper |
| of a longer pipe, of a larger box | lower `hertz` of `exhaust.rings`, of `intake.rings`: they stay where they are as the engine turns faster |
| breathing, hissing | `exhaust.noise`, `noiseHertz` |
| humming at an idle, stumbling at it, louder at it | `hum`; `stumble`; `idleLiftDb` |
| humming through the floor under who sits in it, or not | `body.levelDb`; `body.strengths` alike for a hum, unlike for a rumble; `body.rings` for the tones of the body |
| racing: loud with the pedal up as well | `exhaust.closed` nearer to 1 |
| clattering, knocking | `block.valves`, `block.knock` |

`DuctSound.none`, `BlockSound.none` and `BodySound.none` are not heard and cost nothing.

**`body` is what the engine shakes**, a low rumble for who sits in the car. `CarSources` has it under the seats, up to 30 m away and thrown back by no wall: from a camera behind the car it is 16 dB softer. A closed cabin dulls what is outside of it and not this: give it a bus of its own, `ofBody`, beside the one with the `LowPass`. Without `CarSources` its sources are those of `mine.bodyPlaces(floor)`.

**Another value may be set at any time**, by a slider or as cams switch at 5500: it is heard after 21 ms, by a fade of 21 more, without a click, and the shaft turns on from where it was. Only the newest counts, so set as many as you like. Which sources are heard, if there are too many, goes on by the levels of the first one.

**A physics that computes each firing tells how strong it was**, and misfires and a rough idle are its own:
```scala
engine.fired(cylinder = 2, share = 0.93)
```
1 is what a firing at that `load` gives on the mean, 0 a misfire. **When a cylinder fires is by `rpm`; what you tell is how strong its next ones are, in their order.** So ten told at once by a late frame are heard one after another at their usual distances. Up to eight wait for each cylinder, then the oldest is passed over;
of a cylinder that is told nothing the unevenness of its `EngineSound` is heard, as if nobody told any.

## 3. Tyres
```scala signatures
new TyreVoice(first = TyreSound(), seed: Long)
tyre.rolling = 0.0; tyre.slip = 0.0; tyre.load = 1.0; tyre.tone = 1.0; tyre.road: RoadSound; tyre.sound: TyreSound
```
- `rolling`, m/s. `load`, 1 for its share of a car that stands, 0 in the air: then it is silent. `tone`, times as high a squeal: for a tyre that is hot, worn or soft, by whatever your game thinks of it.
- **`slip` is counted in what you like**, as `slipFrom`, where the squeal begins, and `slipFull`, where it is all there: 1 and 4 m/s of rubber over the ground at first. A game that has shares of the slip of the best grip says `TyreSound(slipFrom = 0.8, slipFull = 1.5)`.
  Of slips along the wheel and across it give `Math.hypot` of the two; no voice tells them apart.
- `TyreSound` has `squealDb` and `squealHertz`, `spread` for its rasp, `rubDb`, `rollDb`. `car.tyre = …` sets it for all of a car, each wheel at a tone a little its own: four of one tone beat.
- **A road is numbers and no name**: `RoadSound.asphalt`, `setts`, `grass`, `gravel`, `kerb`, or `RoadSound(hum = 0.7, swish = 2, swishHertz = 900)` for a wet one of yours. Keep them in `val`s: one made anew each frame is garbage.

## 4. The whine of gears
```scala signatures
new GearVoice(first = GearSound.road); gears.sound: GearSound
gears.rpm: Double; gears.load = 0.0; gears.gear = 0
```
- `rpm` is of the drive shaft, behind the gearbox: the wheels of the car, times `axle.ratio`. `gear` is 1 for the first, -1 for the way back, 0 for none.
- `load` is what presses the teeth: 1 for all that the engine can pull with, below 0 when the car drives the engine, 0 with the clutch pressed. At rest, in no gear and with no load it is silent.
- **Teeth give the tone**: that of a gear is `driven` × `rpm` / 60 hertz, that of the axle `driving` × `rpm` / 60, so it jumps with each gear while the axle only climbs. Take the ratios of your car, by teeth that have them:
```scala
val short = GearSound(gears = ArraySeq(GearPair(13, 41), GearPair(19, 37), GearPair(25, 34)), axle = GearPair(9, 41, moreDb = -3))
car.gears.sound = short
```
- `GearSound.road` is hardly heard in the seat and not at all behind the car; `GearSound.straight`, of a race car, shouts. `levelDb` is for `fullRpm` under all of the load, `moreDb` for one pair, as for the way back, which has straight teeth in a road car too; `coast` for the whine with the pedal up, `overtones` for how sharp it is, `wavers` for a wheel that is not round.

## 5. The wind, a propeller, any voice on a body
```scala
val wind = new WindVoice(WindSound())
val ears = new VoiceSources(sound, wind, WindVoice.places(), hasEcho = false)
```
```scala
wind.speed = airspeed
ears.follow(head, isCarried = true)
```
```scala signatures
new VoiceSources(world, voice, places, bus = null, radius = 0.3, reach = 900, hasEcho = true)
new PropellerVoice(first = PropellerSound(), seed = 0); propeller.rpm = 0.0; propeller.load = 0.0; propeller.aside = 1.0
VoicePlace(output: Int, at: Pga3dPoint, levelDb: Double, directivity = Directivity.none, ahead = Pga3dVector(0, 0, 1))
```
- `WindSound()` is that of an open car with its side windows down, by [measurements](https://www.ingenieur.de/fachmedien/laermbekaempfung/maschinenlaerm/gehoerbelastungen-beim-cabrio-fahren/): with `WindVoice.places()` 72, 85 and 93 dB(A) in the seat at 50, 100 and 150 km/h. From 100 km/h on it drowns an engine that does not pull.
  **It is a rumble**: by the bare pressure 15 dB more, 100 dB at 100 km/h, so leave room for it, `fullScaleDb` of 112 or a slow [`Compressor`](../sound/README.md#5-buses-effects-what-a-player-sets).
- **Less of it**: `gain` of its bus or `levelDb`, which is meant at `at`, m/s; `from` is a speed up to which it is silent. Side windows up take 5 dB; in a closed cabin `silencer = 600`, and a `LowPass` on the buses of all that is outside of it.
- `PropellerSound`: strengths of the blades, `radius` in metres. `rpm` is its own, behind its gears; `aside` is 1 for who sees it from its side and 0 from ahead.
- **To replace one part and keep the others** is to make the others alone: your recorded engine as a `SoundSource`, four `TyreVoice`s and a wind in `VoiceSources`. `CarSources` is no more than that, for an ordinary car. `mine.places(bonnet, exhaustEnd)` are the places of an engine; any `SoundVoice` of yours goes into `VoiceSources` too.

## 6. By ear
`sbt drift/run`, Tab, "tune the car by ear": all numbers of its engine, tyres, gears, wind and the sides of its exhaust, dragged while it drives; Shift frees the engine. "copy all numbers" gives a text, for a file of yours or for
`sbt "drift/run --wav car.wav rev eight engine.exhaust.silencer=1200 tuning=car.txt"`, which writes a sound file without a window.

In your own game the same is `SoundNumbers`, for `EngineSound`, `GearSound`, `TyreSound`, `RoadSound`, `WindSound`, `PropellerSound`, the `Directivity` of `sound`, and a case class of yours that `derives SoundNumbers`:
```scala
val louder = mine.withNumber("exhaust.levelDb", 107)
val kept = louder.text
engine.sound = EngineSound.eight.changedBy("exhaust.silencer = 1500")
for (number <- mine.numbers) println(s"${number.name} is ${number.value}")
```
A name that is not there and a number that cannot be are an `IllegalArgumentException` that says what can. **How many cylinders, rings and gears there are is not among the numbers**: a text of a six is for a six.

## 7. What it costs, what goes wrong
- Of a core of a desktop, at 48 kHz, whatever its revolutions: an engine 0.8 % with four cylinders, 1 with eight, its exhaust alone 0.4; a tyre 0.55; gears 0.35, and nothing while they are silent; the wind 0.25; a propeller 0.2. **An ordinary car is 3.4 %.** One that is not heard, by its distance or as the quietest of too many, costs nothing.
  Cheaper: `DuctSound.none`, `BlockSound.none` and `BodySound.none` for cars of others, and one `TyreVoice` for all of their wheels.
- No voice leaves garbage while it plays. **A value of an engine that was not there before is measured, 2 to 3 ms of the loop**, up to 60 the very first time: keep those you know in `val`s, and a `new EngineVoice(value)` before the drive has measured it.
- **It is an organ**: strengths all alike, no `unevenness`, no `noise`. **It hisses**: a `silencer` too high. **It whines at one tone as it speeds up**: a ring under 0.3 octaves wide.
- **An idle is as loud as the drive**: less `idleLiftDb`. **Nothing at all**: `follow` is not called, `rpm` is 0, or `sound.explain(source)` of a source in `car.sources` tells.
- A voice sounds in one `SoundWorld`, and is told on its thread, that of the loop.
