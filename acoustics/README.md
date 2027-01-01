# prostor-acoustics

A head for `prostor-sound`, and walls. Who wears headphones hears what is ahead, behind, above and at which side, for each ear gets a sound as late, as loud and as coloured as a measured head would let it through. A car goes behind a house and is dull; a street, a tunnel and an open field sound different, by headphones and by speakers. By Steam Audio, in a build of our own.
It is optional, a line of `build.sbt` beside `prostor-sound`; it takes meshes of `prostor-model`, no scene, no Vulkan. How it is made and what was measured: `DESIGN.md`. Hear it: `sbt headphones` and `sbt walls`, of `examples/small`.

## 1. The head
```scala
val acoustics = new AcousticWorld(AcousticQuality.Usual, ears = Ears.Headphones)
sound.space = acoustics
```
In a `ProstorApp` it is `app.scope(new AcousticWorld(…))`, closed with the app. Nothing else changes: sources, buses, `explain`, `SoundRecording` are those of `sound/README.md`.

```scala signatures
new AcousticWorld(quality, ears)
acoustics.ears: Ears; acoustics.quality: AcousticQuality; acoustics.close(): Unit
```

**`ears` has no default, for no system tells what a player wears.** Ask them in your settings, or decide:
- `Ears.Headphones`: the head.
- `Ears.Speakers`: plain stereo to the bit, `TwoSpeakers`. A player before loudspeakers has a head of their own, and a second one before it colours all and takes the sides away.

```scala
acoustics.ears = if (hasHeadphones) Ears.Headphones else Ears.Speakers
```
It may be changed at any time and from any thread, in the middle of a sound too: it is crossfaded in 27 ms.

## 2. What to expect
- **At which side** is heard by everybody. **Ahead or behind, how high** is told by the colour of what is above 3 kHz, by a head that is another's: some hear it at once, some mix up ahead and behind. What turns with the camera is told best.
  A dull hum has nothing to tell it by: give a thing in the air some hiss.
- As loud as with two speakers: on the mean over all directions the same, from a single one within 3 dB. A player who changes `ears` need not touch the volume.
- **From below** the head was not measured: under 45° down all is heard as from there.
- **Within 0.25 m, and within the `radius` of its source,** a sound goes over to the middle of the head: a fly at the ear is not made by this.
- What has no place, `sound.flat`, goes by the head: music is as it was mixed.
- All comes 1.3 ms later than by two speakers: the head lags by 64 samples.
- Without walls that is all: no shadow, no echo, no thread.

## 3. Walls
```scala
val houses = acoustics.add(AcousticMesh.of(town))                                     // beside the loop; `houses.close()` takes it away
val lorry = acoustics.addMoving(lorryBox, AcousticMaterial.steel, name = "a lorry")   // a Pga3dAABB in its own axes
```
And each frame, before `sound.next`:
```scala
lorry.move(lorryPose)
```
```scala signatures
acoustics.add(mesh, place = Placement.id): StandingMesh; acoustics.addMoving(box, material, name = "a moving box"): MovingBox
AcousticMesh.of(model, name = null, materialOf = AcousticMaterial.of): AcousticMesh; new AcousticMesh(name, parts); AcousticPart(mesh, material, place = Placement.id, lod = 0)
AcousticMaterial(absorption, scattering, transmission); AcousticBands(low, middle, high)    // up to 800 Hz, up to 8 kHz, above
acoustics.lines: FlatArray[Pga3dEdge]; acoustics.hasMirrors: Boolean
```
- **What stands** stops sounds and throws them back. `AcousticMesh.of` takes a node named `acoustic`, or parts of the use `MeshUse.Acoustic`, if the model has any; else of all that is drawn the coarsest versions that are off by half a metre at most, without what is under a metre, markings, dust and what bends.
  Some 30 000 triangles within a few hundred metres are plenty. **Few large ones, not many small**: each sound asks mesh after mesh. A streamed world adds and closes them by regions.
- **What moves** is a box, only stops sounds, and throws none back: a lorry beside a car is not a wall. **Who sits in it, or sounds in it, is not shut in**: give the listener's own car one like any other.
- **Materials** go by a word in the name of the model's: asphalt, concrete, brick, rock, gravel, grass, soil, snow, water, wood, glass, steel, fence, foliage. Without one what light goes through is glass, metal is steel, leaves and what is cut out are foliage, and the rest is plaster. A game's own names:
```scala
val fort = AcousticMesh.of(town, materialOf = material => if (material.name == "palisade") AcousticMaterial.wood else AcousticMaterial.of(material))
```
- **A shadow** comes and goes softly, by how much of a ball around the source is hidden: of its `radius`, but no smaller than a third of the way, up to 2 m, or a corner would switch an exhaust off and on. It takes 15, 21 and 24 dB in the three bands at most, for sound goes round corners: the way itself is not looked for. A thing on the ground is not shadowed by a ground up to 0.5 m too high.
- **Echoes** are of the place: how long after, how loud, from where. Of a single wall, a street, a hall; what a floor gives back within 10 ms is one with the sound itself and is left out, so a flat field is to the bit as without it. Things within 5 m of each other share theirs, and only the loudest places have any: 1, 2 or 3 by `quality`.
  What only the listener hears, the wind at their helmet, has none: `hasEcho = false` of its source. Echoes, near walls, tail and hum come out on `sound.echoBus`, `outside` if you name none, and pass no bus of their sources, whose volumes count all the same: a volume, an equaliser and a meter for the walls alone, [`sound/README.md`, 5](../sound/README.md#5-buses-effects-what-a-player-sets).
- **A near wall is a mirror**: up to 12 m from it, and within 30° of upright, a thing is heard once more from behind it, as late and as much of it as the wall is there, 190 times a second. So from a car at 150 km/h each post, each gap and the end of a wall goes by for itself, and beside a wall the tyres hiss with it.
  From 12 to 20 m away it becomes one of the echoes, at the same loudness. The nearest walls of the places that echo have it, 2, 4 or 6 at once by `quality`; nothing is told but the meshes.
  - **It is loud by `echoDb`** of a source: a car that is heard from its seat as loud as by a wall has walls that nobody notices, `sound/README.md`, 2.
  - **A post has to be in the mesh**: `AcousticMesh.of` may take a version of a model that is off by half a metre, and leaves out what is under one. Give fences and barriers parts of the use `MeshUse.Acoustic`, posts as boxes. Bars and wire are a sheet of `fence`, which is soft.
  - **By itself a tone gets louder and softer** as a wall comes nearer, for it meets its mirror: that is what one hears of it.
  - `acoustics.hasMirrors = false` leaves near walls silent, as what comes within 10 ms, and all others to the echoes: at any time, it is faded.
- **A closed place rings on** after the rays have ended, for as long as its size and its walls make it: a tunnel of concrete 3 to 4 s, a room as Sabine says, a street hardly, 25 dB less after half a second, a field not at all. Who drives out hears it end within some 20 m.
- **It hums** at its own tones, 20 to 125 Hz: a tunnel by its width and its height, a garage by all three sides. Nothing is told: the rays find the size. A low source, an exhaust, wakes it, up to 18 dB over the sound a metre away; by small speakers nobody hears it.
  **Close what is closed**: through a gap in the walls or a floor that is missing the rays fly out, and it rings and hums less, or not. A room of another shape hums as a box as large.
- `sound.explain(car)` says "−19.8 behind `houses`", and who is hidden gives way to who is not. **To see them**: `for (edge <- acoustics.lines.iterator) app.lines.add(edge.a, edge.b, LineColor.yellow)`.

## 4. Quality and price
| `AcousticQuality` | The head | Echoes: places, seconds by rays; near walls at once | 16, 32, 48 sounds with the whole mixer, no walls; in a town; in a hall that rings on and on |
|---|---|---|---|
| `Light` | the nearest of 1250 directions | 1, 0.7; 2 | 2, 4, 6 % of a core of a desktop; 3, 5, 7; 4, 6, 8 |
| `Usual` | the four nearest, mixed | 2, 1; 4 | 3.5, 7 %; 4.5, 9; 8, 12 |
| `Finest` | the same | 3, 1.5; 6 | 48: 10 %; 12; 20 |

On a Steam Deck `Light` takes 3, 6.5, 11.5 %; in a town 6, 12.5, 19; in such a hall 6.5, 12.5, 18.5.
That is the thread of the mixer, never the frame; `sound.settings.heard`, 16 to 48, is the handle beside `quality`, and `sound` tells its share: `device.load`. For a handheld take `Light`.
**With the first wall a thread `sound rays` begins** and ends with `close()`: 2, 5, 10 % of another core for `Light`, `Usual`, `Finest` in the same town, 3 for `Light` on a Deck. A box that moves costs next to nothing.
20 ms to make and some 30 MB outside the heap, a millisecond for each thousand triangles that are added: with the level, or beside the loop, not in a frame. No garbage.

## 5. Traps
- **One `AcousticWorld` for one `SoundWorld`**: it remembers something of each sound.
- **Change `ears`, not `sound.space`**: a space that is taken away in the middle of a sound takes its end along, and that clicks.
- `close()` in any order with the device, or while it plays: the head fades, two speakers go on in its place, and it returns after 0.1 s at most. It waits for the mixer, never the mixer for it. A second one does nothing. Meshes and boxes may be closed before it or after.
- **A mesh is not the picture**: a door that opens stays shut until its mesh is closed or it is a box. A wall that is a single sheet stops sound from both sides, and one that is thin and has two is met twice: its `transmission` is the mean of both.
- **An echo that is not there**: `acoustics.lines` first; then the source, for one of the quieter places has none.
- `NativesException`: the jar for the system is not on the class path. `prostor-acoustics` brings those for Linux and Windows, x86-64; the message has the line for `build.sbt`. They are unpacked once into the caches of the user; `-Dprostor.phonon.path=<file>` takes another library.
- **To ship it**: `NOTICES.txt` of the repository has all that its licences ask for, `THIRD-PARTY.md` what they are.

## 6. A test that hears
```scala
val bee = sound.play(buzz, Pga3dPoint(3, 0, 0), levelDb = 80, isLooped = true)      // to the left, for z is ahead
val heard = SoundRecording.of(sound, frames = 60, dt = 1.0 / 60)((_, dt) => sound.next(dt, still))
def loud(ear: Array[Float]): Double = ear.map(sample => sample.toDouble * sample).sum
assert(loud(heard.left) > 4 * loud(heard.right))
```
`heard.writeWav(file)` is for ears. The same to the bit from run to run on one computer; another processor may round otherwise. In a recording the thread of the rays stands still and its work is done by the clock of the samples, so walls are the same each time too.
