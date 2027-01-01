# prostor-acoustics: how it is made

For who changes the module; how to use it is in `README.md`. Measured on a Ryzen 9 5950X beside other load, medians, 2026-12-28; `AcousticSpeedSuite`, `HeadSuite`, `ShadowSuite` and `EchoSuite` tell the numbers anew.

## 1. The seam
- **`AcousticWorld` is a `SoundSpace`** and no more: `sound` knows nothing of heads, and hands over blocks of 256 samples with a direction, a distance and a way, 0 until 128. A way is a `BinauralEffect` of Steam Audio, all 128 made at once, for on the thread of the mixer nothing may be made.
- **What `sound` got for it**: `SpaceBlock.metres`; two blocks of silence after the end of a sound, `SpaceBlock.ringBlocks`, for a head is 64 samples late and rings for 217 more, and cut off there it clicks: 66 times the bend of the tone in `AcousticWorldSuite`, where 2.5 is allowed; `isFirst` also after another space had the way.
- For walls: the place of a sound in the world, `answer` for what the place gives back, `passing` and `behind` of a source; `sound/DESIGN.md`, 4 and 5.
- **Without walls nothing of them runs**, and where nothing stands between and nothing echoes the bits are those of the head alone: `ShadowSuite` compares, over flat ground too.

## 2. A block
`AcousticWorld.hear`: the sound goes through the head, `PhononHead.turn`, and with √½, as `TwoSpeakers` gives it to each ear, onto the bus.
- **Each way has a share of the head**, 0 to 1, that goes by a quarter a block, the rest being two speakers. A change of `ears` and `close()` only tell where it is to go. It begins a step below 0: the head gets one block that nobody hears, for one that begins with an empty memory begins with a step, 13 against the 2.5.
- The direction is that of the end of the block; Steam Audio itself crossfades from the filter of the block before, over 64 samples.
- **The middle** is its `spatialBlend`, which pulls loudness and delay of both ears together: the larger of the nearness to the `radius` and that to 0.25 m. The nearest direction does not know it, so `Light` takes four there too.
- A direction that is none, nan or of no length, is the middle: the library would look for it in its table.
- **No waiting**: `hear` says that it is in, then looks whether the natives are gone; `close` says that they go, then looks whether somebody is in. Before that it waits until no way has used the head for 40 ms, longer than the pauses between the bursts in which a card is fed; if nobody mixes, that is at once.
- **The calls** are `invokeExact` on handles that lie in static fields, through FFM. No garbage once they are compiled. Steam Audio allocates nothing in a block and locks three mutexes, of the counts of its handles, which no other thread touches.

## 3. Walls
| Class | Whose | Does |
|---|---|---|
| `Walls` | any thread adds and closes, the rays put it into the scene | meshes and boxes; the trees are built by who adds |
| `Shadows`, `ShadowFilter` | the mixer | three bands for each way, towards what is known |
| `ShadowTracer` | one for the mixer, one for the rays | a look from the listener to a ball |
| `Echoes`, `EchoPlace`, `PhononEcho` | the mixer | which sound goes to which place; folds it with the response |
| `EchoTail`, `Hum` | the mixer | what comes after the responses, and under them |
| `UprightWalls` | who adds a mesh | the triangles of it that may be mirrors, in cells of 16 m |
| `MirrorFinder` | the rays | those of them that may mirror a place within the next moments, plane by plane, and what stands before each plane |
| `MirrorImages`, `MirrorPatch`, `MirrorImage`, `PlaceHistory` | the mixer | how much of each plane is there, which are heard, and each read out of what its place has sent |
| `PhononSimulator` | the rays | rays, the response of each place out of them, and what still flies, `Flight` |
| `Enclosure` | the rays | what the mixer is told of the place: how it rings on, and how large it is |
| `SoundRays` | the thread `sound rays`; in a recording the mixer | a step each 20 ms: takes changes in, all shadows, echoes each 150 ms |

- **The two threads tell each other numbers** by `SharedNumbers`: who writes never waits, who reads something half written keeps what it had.
- **The library forbids to change a scene that somebody looks into.** The mixer looks into it itself only for a sound that begins, whose first blow would else come through the wall: it says that it looks, then whether somebody changes; the rays the other way round, and wait. If it is being changed the sound begins as if it were hidden.
- **A recording has no other thread**: the mixer does the steps by the clock of its blocks, so two are the same to the bit. For that the library has one thread of rays and a fixed seed.
- `close()`: the rays end what they are at, 11 ms at most, then as for the head. `SoundRaysSuite` closes meshes, boxes and world in any order, forty times in the middle of all.

**A shadow.** 32 points in a ball around the source, `ShadowTracer.ball`: of its `radius`, but a third of the way at least, up to 2 m; the share that is seen, and for the rest what the material lets through, never less than 0.178, 0.089, 0.063 of the pressure, −15, −21, −24 dB. Two walls are the root of their product, or a house would be a wall squared.
- **With the `radius` of an exhaust, 0.3 m, a corner was a switch**: a car that came round one at 10 m/s, 40 m away, went from −18 to −2 dB within 0.1 s; now 0.4. 16 points would make steps of a sixteenth in so large a ball.
- A point behind a wall that the source stands before is not counted, or half of its sound would go for who hears it from its own side.
- The boxes are asked by us, `BoxPlace`, 0.03 µs each, for most are nowhere near the way, and 0.5 one that is: in the library 32 of them for 32 sources took 6 ms. A box with the listener or the middle of the source in it is passed over. `Pga3dOBB` gives the same answers, `BoxPlaceSuite`, but makes objects for each.
- **A ground that is coarser than what stands on it** hides wheels: both ends are lifted by up to 0.5 m if a floor is above them.
- The filter goes a third of the way in 50 ms; a car that leaves the cover of a house at 10 m/s bends its tone by 1.0 of itself, 2.5 is a click.

**An echo.** Rays from the listener, at each hit a look to the source; the power that comes, by time and direction, is made into a response of noise, and the sum of the sounds of a place is folded with it.
- **Four directions of the world**, the corners of a tetrahedron, each with a noise of its own, through the head as four sounds far away. The library makes channels of spherical harmonics instead, with one noise for all, and has a table from them to two ears whose bass is wrong.
- **As loud as it is.** The library scales a response for a reverb of its own. Now a wall is within 1.8 dB of the mirror image of the source on the mean over eight directions, from 8 to 40 m, and 3 to 13 ms later, for what it scatters comes after. A closed room of 600 m³: 1.96 to 2.03 s for 60 dB where Sabine says 2.10 and Eyring 1.99; with a quarter absorbed 0.77 by 0.84 and 0.73. All echoes together are 0.6 to 1.1 dB under the formula.
- **What comes within 10 ms is left out**, and so is a first hit whose mirror image would, but near walls are heard in another way, below: to the ear one sound, but as noise beside the sound itself it is a rasp, and the ground under each car would make it.
- **Bins of 5 ms**, 10 in the original: a wall at 8 m came as a smear.
- **A ray is a beam.** It stands for a part of the sphere, twice its share so that neighbours overlap, the more the fewer go on, and from where it was scattered for a whole steradian. The lobe by which it meets a mirror is as wide at the source as that beam: solid angle · ((way until the wall + way to the source) / way to the source)², 0.25 to 2π.
  So one ray brings about half of what the image in that mirror does at most, however near to the source it ends, and its neighbours bring the rest. The lobe is 1 in all before the wall, for what would go under it is thrown up: no division by a cosine.
  Before, the lobe had 0.25 at the wall everywhere. One of the few rays that are scattered, then thrown onto the road 1.5 to 4 m from the source, brought up to 94 % of a run: its 4 for the three that had ended, 4 to 10 for the cosine at a slant, and 1 / r². About once a minute all echoes were 6 to 12 dB louder for 150 ms.
  Between guard rails, 10 000 runs, all but a thousandth now lie within 2.4, 1.7 and 1.3 dB over the median by quality, before 7.6 to 9.6; between two mirrors on a road each run of `Usual` is 0.6 to 1.9 dB under the images by hand, before 3.7 under to 7.6 over. By 64 times the rays both ways tell the same, so the mean is right.
  What is left: a ray caught between the underside of a rail and the road, 3.8 dB once in 10 000 runs, 5.1 once in 3000 of another scene. `EchoRunsSuite`.
- **Late echoes of an open street** are too loud where rays are few, those that lie flat are one or two: between 0.3 and 0.5 s `Usual` has 1 to 2.5 dB too much, `Light` 5, and in a town 10. Before, `Usual` had 3 to 11, `Light` 5 to 8, all of it in leaps.
- **Rays**: all find the first wall, a quarter goes on, and half of those after 8, 16, 32, 64, 128 and 256 bounces, to the end of the response: a tunnel has a wall each 15 ms. A wall 40 m away is −3.4 to 0.3 dB off the image from one direction to the next with 1024 rays, −0.5 to 0.8 with 2048.
- **Places**: a sound within 5 m of a place shares it and it goes with the loudest; one that is 6 dB louder than the quietest place takes that over. What a sound gives is taken before its shadow and before 1/r, for the rays know the way, and of one that is loud on one side the mean of all of them, `SpaceBlock.around`; times `echoGain`, that of a car heard from its own seat.
- A new response is crossfaded over a block. After a cut the place is silent until its rays are back, one step, and a sound that goes on comes into it within a block: a wave cut in the middle is a step, and all walls hissed with it, 35 times the bend of the tone.

**A mirror.** Echoes are found each 150 ms, 6 m of a drive at 150 km/h, and a wall under 1.7 m away was silent: posts blurred. So what stands near is heard as an image of the place behind it.
- **One number parts image and echo**: the way from the image to the ears. Up to 25 m all of it is an image, from 40 m on an echo, between them cos and sin of one angle; `iplSimulatorLeaveOutImages`, ours, takes the mirror of a first hit off the rays by the same number, and leaves what the wall scatters. Drawing away from 1 to 40 m a hiss is nowhere off one line by more than half a decibel.
- **It is read out of the ring of its place**, 0.17 s of the sum that also goes into the echoes, by the reader of `sound`; how late, by three turns of a fixed point from where the place was when it sent what arrives now. So Doppler is right by itself: onto a wall at 150 km/h 1279.3 Hz of 1000, along it 1000.00.
- **How much of the wall is there** is measured on the patch from which the image comes, half as long as √(λ d₁ d₂ / (d₁ + d₂)), at waves of 500, 2000 and 11 000 Hz: three lines, 16 parts each, edges met exactly, so that nothing comes in steps. Half of the patch is half of the pressure, as behind the edge of a screen. Under its middle there is no line, for a low wall is mirrored by its ground. A post of 0.3 m is bright, for the short waves have a small patch. Under 500 Hz it throws back as much as at 250: by Fresnel 3 dB less at 125 Hz, 6 at 63. There it lies 11 dB under the engine and is not heard.
- **What is hidden**: planes along each other take from each other's parts, so the far side of a thin wall, or of a post, is no second mirror, and a house shows through a gap. Whatever else stands before, as the front of a garage, the rays look for each 20 ms, from both ends, as for a shadow; the walls along it they leave out, or a house behind a gap of 5 m came 40 ms late at 150 km/h.
- **A wall that bends** by less than 10° from piece to piece, within 0.3 m, is one: the mean of its planes by what is heard of them. One after another they would beat.
- **The mixer measures, the rays only fetch**: a post passes in 50 ms, ten blocks but two looks. What they fetch reaches 8 m farther than is needed, for a run of echoes stands between two looks. At most 128 triangles for a place, the nearest.
- **The image of a whole place**, not of each sound: a car is nine of them, and four walls were 36 heads. So its comb has one distance, that of the loudest.
- With who listens in the car **both ways are counted**, that to the ears too, though `isCarried` hears no delay of it: else the comb of a wall at 1 m, from an exhaust 2 m behind, would be three times too narrow.
- **In the bass it is a comb and no gain**: a wall 3 m beside a car comes 10 to 13 ms after the sound itself, so 38 to 52 Hz are taken and 76 to 100 given. In noise each hertz is within 0.1 dB of the image by hand; where rays bring what a wall scatters beside it, a third octave in the dip is up to 1.4 off. An engine at 4500 turns has one line there, 37.5 Hz, in the very dip: −3 dB, −7 with `echoDb` 6. The rays alone gave +2 dB there.
- A cut, a place that jumps, `hasMirrors`: the old images go on as they went and fade in 21 ms, new ones rise. One that comes from the side, as a post does, is there at once.

**A tail.** Folding grows with the length of a response, and few rays would be left after 3 s. But what flies late in a closed place fills it evenly and dies evenly, so a rate and a level are enough.
- **What still flies** the rays count beside the echoes, every 50 ms: how much in each band, where, how widely spread. All rays tell it, wherever the source is, so it is steady where the echo of one source is not.
- **`closure`**, 1 for a closed place and 0 for a street: how fast that leaves into the open, 6 a second to 2.5, by how many directions meet a wall at all, 0.75 to 0.95. A long tube leaves by 1, a street by 8, a garage without its gate by 12; a single wall loses nothing more after the first look, hence the second.
- **Late echoes are levelled** in closed places, `prostor_late`, over from the 50th to the 150th millisecond: 4π c W / V, W what flies and V the box that is as widely filled. By chance one or two rays near the source made a late echo louder than an early one. How much of the source gets into the place at all, a car before the mouth, is told by the first 0.4 s.
- **The rate** is that between the first and the last half of the response, and in a tube, which fills on, a little more for what thins out. In the open that of the last run counts, and the level falls by 6 dB a run: with means alone the tunnel was heard for seconds behind the car.
- **`EchoTail`** is a network of eight delays, 0.57 s together, that feed each other through Hadamard's matrix and lose what walls and air take in three bands. Four steps of shorter delays before it make it dense at once. One for all places, for a tail is of where the listener is; what each sound sends into it is told apart, at the entrance. The levels stand at the exits, so that who leaves takes them down at once.
- **No seam**: the response goes and the tail comes within 40 ms, their powers one together. In the room every twentieth of a second lies within 2 dB of one line over 60 dB.
- Out of a tunnel at 30 m/s: as in the field 8 m behind its mouth but for 0.3 dB, before and after.

**A hum.** Rays carry energy, not waves; between walls 10 m apart 34 Hz stands still.
- **By itself, from what flies**: the spread along three axes is that of a box, side √(12 · variance), 0.1 s after the sound, when it has filled a room and is not yet gone from a tunnel. A tunnel of 10 × 6 m is told as 10.3 × 5.9, a room of 8 × 12 × 5 as 7.9 × 12.3 × 5.0, however it is turned. So the caller tells nothing, and a garage hums that nobody has thought of. The rejected handle, `Tunnel(width, height)`: a second truth beside the walls, for each place, and who drives in would have to be told of too.
- **`Hum`** has the 47 lowest tones of the box, up to 3 half waves along a side and 2 up, each woken by where the source stands and heard by where the ear is: 4πc² ε a(source) a(ear) / (V ω λ) of the sound a metre away. In a side longer than a wave gets before it has died no wave stands, so of a tube those across it are left.
  A tube of 10 × 5 m has 34 Hz twice, across and up: 11 dB over the sound a metre away in the middle of the road, 6 at a quarter of the width, where the one across stands still; a street has nothing.
- At most 18 dB, by damping and not by a limiter: small rooms lose their lowest tones through doors and thin walls that nobody has told of. Where many tones share the band the echoes have their sum already, and each is divided by how many.
- One sample of eight is enough for it.

## 4. The library
`tools/acoustics-natives` fetches Steam Audio 4.8.1 and two things it is made with, each by its commit, applies `tools/acoustics-natives.patch` and compiles in containers named by their digests, as `tools/ktx-natives` does: AlmaLinux 8 for a glibc of 2018, MinGW on Debian for Windows. The same bytes come out each time, but for the build id of the library for Linux, which was another once in four times.
- **Our own build, for that of Valve holds closed parts of Intel** and is 40 and 53 MB against 6.2 and 6.9. Without IPP and MKL a head costs 1.7 times as much.
- **Left out too**: MySOFA with zlib, two more licences to read heads from files that nobody asks for; Embree, Radeon Rays, TrueAudio Next; `phonon.rc`, which calls the file Valve's.
- **Not taken**: Resonance Audio and Project Acoustics, which are archived; our own rays through callbacks of the library, which go up into Java for each batch; baked reflections and paths, for nothing is baked here.
- It is compiled for x86-64-v2 and picks AVX2 itself where the processor has it.
- **MinGW**: GCC keeps the stack of Windows at 16 bytes and moves 32 as if it lay at 32, a crash; the assembler is told to write moves that ask for nothing, `-muse-unaligned-vector-move`.
- **Structures** are laid out by hand in `CStructs`. The script writes sizes, offsets and numbers as both compilers see them in the headers into `layouts.txt`, and `CStructsSuite` compares.
- The licences lie beside the libraries, their list is `LICENCES.md`, made by hand from `sources.txt`. Apache 2.0 wants a word in each file that was changed: `Changed for Prostor`.
- `PhononLibrary.build` names the folder it is unpacked into. Other bytes are another number, and `PhononNativesSuite` holds the sums.

| Changed in the source | Why |
|---|---|
| `hrtf_map.cpp`, `levelBass` | below |
| `sse_float4.h`, `avx_float8.h`: loads and stores that ask for no alignment | some of its tables have none, and it crashed |
| `sampling.cpp`: the seed is not the clock | the same rays in each run |
| `prostor_shadow`, added | a ball, three bands and the name of the mesh in one call; the lift over a coarse ground. Its own direct effect makes a tree of calls for each and lets rays go on behind the source |
| `energy_field.cpp`, `reflection_simulator.cpp`, `reconstructor.cpp`; `prostor_late`, `prostor_flight`, added | echoes and the tail, 3 |
| `overlap_save_convolution_effect.cpp`: folds as far as there is something | a street rings for a part of the time a response has |
| `triple_buffer.h`: the newest that was written wins | what was written while nobody read was lost, so an echo was of the place before |
| `CMakeLists.txt`, `pch.h`, `float4.h` | what only Visual C++ has; without MySOFA; an old ABI that GCC 14 refuses |

## 5. The head itself
Subject 124 of CIPIC, a dummy measured from 1250 directions a metre away, 218 samples each at 48 kHz.
- **Its bass was wrong.** A wave of metres does not notice a head, but here the far ear was louder by 3 to 5 dB under 100 Hz, as measurements often are down there; and the sum of each response, its gain at 0 Hz, was below 0, all upside down.
  Upside down is heard where the head is mixed with what did not go through it: in the middle, in the 27 ms of a change. `levelBass` turns it round and brings each sum to their mean by a low-pass with a corner at 255 Hz. Now the near ear is louder by 0.7 to 1.2 dB from 60 to 250 Hz, and above 500 Hz nothing has changed.
- **Its loudness**: 0.952 makes the power at both ears together, 100 Hz to 10 kHz with each octave alike, on the mean over the sphere twice that of the sound. From single directions −2.6 to +1.6 dB: ahead is quieter, aside louder, as with a head. Under 200 Hz ±0.7 dB.
- **The time between the ears** is that of long waves round a ball of 8.75 cm, 3 a sin α / c, to 70 µs: 563 for 45°, 792 and 833 for 90 to the right and left.
- **Between the ears** 19 to 21 dB from 3 to 10 kHz, 5.4 around 1 kHz.
- **Ahead, behind and above** differ by 3.8 to 5 dB in each third of an octave from 1 to 16 kHz.
- The dummy is not even: 1.2 dB louder from the left than from the right. Left as it is, for no mirrored set was measured.
- The table of the same file for sound from all sides at once has neither the levelled bass nor the volume, and is not used.

## 6. The price
µs a block of 5333, everything in it, the loop too; beside a load of 25 to 30 the desktop is up to a tenth slower, once by half. Blocks of `Finest` in a town go up to ten times slower for some hundred in a row there, by the time of the processor too, and most likely for the memory that others keep busy; so no test of waiting has a clock.

| Heard | 16 | 32 | 48 | a sound for the head |
|---|---|---|---|---|
| two speakers | 47 | 97 | 143 | |
| nearest | 107 | 215 | 359 | 3.7 to 4.4 |
| four | 183 | 385 | 563 | 8.5 to 10 |
| **Steam Deck**, nothing beside it: two speakers | 70 to 102 | 139 | 213 | |
| nearest | 160 | 347 | 605 | 3.6 to 8.2 |
| four | 278 | 598 | 1019 | 13 to 17 |

**With walls**, the same block; a town of 32 000 triangles and 16 boxes, and a hall of 160 m that takes 5 %, whose response is full to its end and which rings and hums. The desktop by the lower tenth of 5000 frames, for it was loaded with 30 to 45:

| | head alone | town | hall | hall without tail and hum | target |
|---|---|---|---|---|---|
| `Light`, 16; 32; 48 heard | 109; 201; 312 | 145; 258; 390 | 221; 316; 420 | 185; 296; 404 | 267, 5 %, for 16 |
| `Usual`, 32 | 351 | 455 | 602 | 556 | 533, 10 %, for 32 |
| `Finest`, 48 | 539 | 650 | 1070 | 997 | 960, 18 % |
| **Steam Deck**, medians: `Light`, 16; 32; 48 | 162; 340; 611 | 326; 679; 1013 | 353; 663; 995 | 318; 608; 936 | 1333, 25 %, for 16 |
| `Usual`, 16; 32 | 279; 595 | 489; 1099 | 898; 1316 | 849; 1278 | not meant for it |

**Tail and hum** are 20 to 75 µs of it, 0.4 to 1.4 % of a core: alone, with one place, 13 to 15 for the tail and 10 to 13 for the hum, with three 20 and 30. In the open they cost nothing. The town was cheaper once, 211 for `Light` on a Deck, as long as who listened stood within a house of it by mistake. In the hall `Usual` and `Finest` are 13 and 11 % over their targets, everywhere else under them. The first design, 4 places for `Finest`, folded to the end, took 31 %: so it has 3, and `Light` one place in four directions instead of a tail alone, for that tells a wall from a room.
**Mirrors**, by the switch, the lower tenth, with a car of one's own: beside a wall 4 µs a block of `Light` and 27 of `Usual`, posts 0 to 10, the town 14 and 50, a tunnel 14 and 45, of `Finest` 63; nothing where no wall is. On a Deck `Light` 10 beside a wall, 33 in the town, 39 in a tunnel, `Usual` with 16 up to 150.
**The rays**, of another core, with 32 boxes: `Light` 1.8 ms a run of echoes, 2.1 % in all; `Usual` 4.4, 4.8; `Finest` 11, 10. Targets 2, 5, 10. On a Deck `Light` 2.0 ms and 2.7 %, a shadow 15 to 17 µs. A shadow 11 µs, with the boxes 11.5; with 16 points 7 to 8, and 16 as long as each box was asked for each point. The town is taken in within 26 ms.

**Numbers under 1e-38** take a hundred times as long on some processors, Intel's more than AMD's, and all that dies away gets there: the end of a response, a filter, a gain. On a weak laptop with an Intel processor a block of `Light` in the town took 380 µs, and now and then for seconds 6000 to 6900, longer than it sounds, of `Usual` 20 000; the desktop 1.9 times its usual, a Deck 1.7. So
- the library takes them for 0 while it folds, turns the head and follows its rays, `prostor_flush.h`, and gives the thread its mode back, for Java knows only the exact one;
- a response ends in zeros at −300 dB, so what is behind its last echo is not folded;
- what feeds back in Scala goes through `Samples.orSilence` once a block: `BandGains`, `ShadowFilter`, `GlidingNumbers`, the tones of `Hum`, and in `StateFilter` each sample. A sound that had died away in a tunnel took 1000 µs without, 390 with.
`DyingAwaySuite` holds it on any processor, by the numbers and not by the time. That laptop now: `Light` with 16, 32, 48 heard 461, 796, 1122 in the town and 548, 844, 1148 in the hall; `Usual` with 32 1839 and 2177.

| Weighed | |
|---|---|
| plain convolution in the JVM | 26 µs a sound |
| responses cut to 193 samples | half the transform, half the price; the targets are met without |
| a head for each listener from a file of theirs | MySOFA and its licences; nobody has such a file |
| only as many effects as sounds are heard | 128 cost 20 ms once and no lock |
| `ears` in `SoundSettings` | a volume is of `sound`, a head is not |
| moving things as meshes in the scene | 6 ms a look, and they would echo from where they were |
| the way round a corner | wants a graph of places, baked; a shadow has a floor instead |
| moving boxes as mirrors | they come 60 times a second and without a speed: at 40 m/s their edges jump by 0.7 m, their fronts by a tenth of a wave of 50 Hz. It wants `Motion` of `sound` for each |
| rays for the images too, each block | 64 rays for each plane to see a sixteenth of a patch: dearer than all, and in steps |
| rays from the source | one set for each; from the listener one set for all |
| the length of the tail from the late echoes themselves | few rays bring them, by chance; what still flies is told by all |
| a bound on what one ray brings, a mean over some runs | the first takes energy away, the second lets a wall come late; the lobe of a beam needs neither |
| a third of a steradian after a scattering | leaps of 5.8 dB between guard rails, by a whole one 2.3 |
| the length by Sabine | a volume and the walls nobody has told of, and a tunnel is no room |
| longer responses | folding grows with their length, and few rays are left at their end |

**Not run**: the library for Windows. **Not told by numbers**: whether a head is pleasant, how many hear ahead from behind by this one, and whether a street sounds like a street.
