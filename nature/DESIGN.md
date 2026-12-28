# prostor-nature: how it is made

For who changes the module; how to use it is in `README.md` and `ROADS.md`, what is still to stand on it in `docs/nature.md`. Stands on `prostor-engine`, for it wants the executor, the time and the look of an app, and has no pass of its own: the ground is a
`MaterialType` with a `VertexMovement`.

## 1. The land is a function
- **`Land` asks `wild`, then each road in its order.** A later road is levelled to those before it: where one of them lies its points keep their height, and it is the one on top. Nothing is kept of what was asked, so any thread may ask, and the card,
  physics and a tree get the same number.
- `at` takes the normal over 0.5 m, the drawn ground over two texels of its window. `hit` steps by the height over the ground, for slopes up to 56°, then halves the last step to a millimetre.
- **Limits of kinds lie in the `Land`, not in the look**: `at` has to tell sand from turf as the picture does, and a game that has no picture, a server or a test, asks too.

## 2. The windows
- **Nine layers of 512², a texel 0.25 m · 2ⁿ**, each a torus around the eye: a texel of the land lies at its number by 512, so a window that moves writes only the strip that is new. Three images: heights in 32 bits; the normal, metres from the edge and
  from the middle of the nearest road in 16-bit floats; cover, openness, the width and the paint of the road in bytes. 16 bytes a texel, 38 MB.
- **A texel follows from its place alone**, so a ground reached by a flight is to the bit the one reached by a jump, which a test holds. Openness reads the window two sizes coarser, filled before.
- **All is counted by one job at a time on the executor of the app** (`WindowJob`), the coarse windows first. The loop asks whether it has ended, tells it the next places and never waits. A strip goes on one thread, a new window on many: with a
  strip in 32 parts the pool woke all cores, the one of the loop too, and frames of 3 ms came from there.
- **What of a window is whole** is kept by the loop alone (`WindowRoom`): when it sends a window off, only what the old and the new place have in common counts, and the whole again when the job says so. Writes to the card go by `uploads.fillPart`, into
  parts that no frame reads any more: the reach has fallen before.
- **`WindowReaches`: how far each size of cells is drawn**, from what is whole, less two patches. It falls at once and grows in 0.15 s. A coarser level bounds a finer one, so between two sizes there is always a whole patch that slides.
  So late windows are coarser ground and nothing else: a test holds the executor back over 200 m, with no hole in any frame.
- Windows go ahead by 0.3 s of the eye's own speed, at most half a patch. That is measured by `GroundEye`, not taken from `Viewpoint.forecast`, which knows the next frame only.
- **From high up the finest are left out**: `lift` is the distance to the nearest ground, by 9 heights around the eye, and a level that would begin nearer than that is neither counted nor drawn.

## 3. The patches
- 16 × 16 cells of two texels, one mesh for all, sizes from 8 m on, by a quadtree around the eye each frame (`GroundPatches`): 200 to 300 patches, as many draws of one batch. A patch has its number from its square, so one that stays is not moved.
- **No crack**: a vertex with an odd number slides to its even neighbour while its distance goes from 0.72 to 0.97 of the reach, so where two sizes meet both have the coarse cells. The distance is counted in the shader from the same whole numbers by both
  patches, so a shared vertex is the same to the bit. One that has slid all the way takes the height of its neighbour as it is, for GLSL allows `mix` by 1 to be off by a bit. The test looks for the sky through a black ground; with the slide 10 % shorter it finds 17 holes. llvmpipe misses one sample in 80 pictures, in the middle of a patch: its own rounding, for it is there again when the eye goes on by 1 mm.
- Heights of the mesh are ±12 cells and are never drawn: the sphere by which a patch is left out comes of them.
- **Rays do not see it**: their mesh is the one before the movement. `Scene` would have to move it for them.

## 4. The surface
- One shader. A pixel on turf reads three noises, two pictures and two layers of the windows; rock, sand, soil and roads are read only where they are, each picture at two sizes, one of them turned, so no square is seen.
- **Far away pictures are not read**: where a pixel covers a sixth of one, it is one colour, and the mean stands for it. So mountains and a flight cost little more than a sky.
- The second layer of a window is read only while its cells slide.
- Rock is read at 5, 31 and 230 m, for mountains at 2 km would be plain otherwise. It lies on three planes, each read where the ground faces it, two only near a border: a switch from one
  plane to another had teeth along each edge.
- **Rows of a repeating picture are seen as a fan of streaks** at low angles, where a pixel spans a whole repeat along the view: pictures and the 13 m noise fade there. The noise of 97 m is pushed aside by that of 1130 m, or its spots stand in rows from 300 m up.
- Roads have no mesh: the distance from the middle is in the window, its derivative the width of a line in pixels, so lines do not flicker and thin out far away. Lines, ruts and grass are painted up to 4 m a texel: at 1.5 a flyer saw the lines end in the middle of a road.
- **Pictures are made by numbers** beside the loop (`PictureMaker`): 0.3 s of one thread, nothing to load or to license.

## 5. Wind
A `Wind` is a row on the card with its place in it, written once a frame, so what reads it changes no parameters. **It keeps how far its gusts have gone and not the time**: a wind that is changed would else throw them about the land. Gusts are four sines with whole
numbers of waves in 512 m, for `gone` to begin anew without a leap, and for a vertex to pay for them.

## 6. Grass
- **One mesh, a square of 4 m**, stands in a torus of squares around the eye (`GrassSquares`), one batch. A square is a slot by its number, so one that stays is not moved; it is hidden where the windows say that nothing can grow in it.
- **All corners of a blade have the place of its root**; the shader makes the blade there: ground, colour, wind, pressing. So a blade that is gone is a point and costs no pixel, and most of those leave the shader before it reads the ground.
- **A square is not seen to repeat**: each pushes the pattern aside by a number of its own, what goes over its edge comes in at the other, and is turned by a quarter. Blades stand in tufts of 1/9 m², which lean outwards; evenly sown they look like a brush.
- **Nothing leaps with the distance** (`GrassThinning`). Each blade has a rank. The share that stays falls with the distance, a blade shortens to nothing as the share comes to its rank, and those that stay get wider, 2.1 pixels at the foot at least. A coarser version has the first
  of them only and begins where the others are gone, so versions are switched without a band in which two are drawn. The distances go by the pixel: a small or coarse display has fewer blades by itself.
- **Colour, normal and openness are counted at the corners**, by the same `kinds.glsl` as the ground's, for a blade is as wide as a pixel. Its normal is mostly that of the ground, or a meadow would glitter and be darker than the ground beyond it.
- **To the end all goes over into the ground**: height, colour, normal, the light that comes through, what it glances off. The ground does its part: turf glances nothing off at any distance, or a low sun drew a bright land beyond a dark ring of grass; and it is
  darker among blades that are near, `GroundView.grassEnd`.
- Another `end`, `density` or `isCards` is another mesh: it is made beside the shown one and takes its place when it is there.
- `press` is asked per corner, 8 circles at most: a picture of what is pressed, with tracks that stay, would be a window of its own.
- **Meshlets do not draw it**: what a shader moves has none (`docs/meshlets.md`). Squares behind hills are left out by `skipsCovered` of the engine.

## 7. What is scattered: woods, stones, things of a program
- **A place follows from its cell alone** (`ScatterCells`): x, z, scale, turn, luck and choice are six hashes of the seed, the column and the row. So a question on any thread, a square that is drawn and a test get the same tree, whatever was asked before; nothing is a list that has to be made first.
- **In a run without a window squares stand in the order they were begun**, or two pictures of one wood differed: at equal depth the first object is seen.
- **A `ScatterLayer`** is a grid with a `ScatterRule`: which model stands at a point of the land, or none. Trees are one, low plants another, 1.5 times closer, stones the third.
- **`near` reads blocks of 8 × 8 cells** (`ScatterBlocks`), made by who asks first and kept in a table of 1024 without a lock: two threads may make one twice, alike. It is inline, so a question makes no garbage.
- **Far away fewer are drawn** (`Thinning`): a scale of 0.7 to 1.3 puts a thing into one of four classes, a half, a quarter and two eighths of all, drawn to 0.2, 0.35, 0.6 and all of `end`. The shader finds the same from the scale of the object and shrinks it to nothing before its square goes, so nothing is told
  to the card and nothing leaps. Those that stay grow by up to 60 % in width, or a far slope would be bald. All of them to 5 km would be 1.9 million at a cover of 1, so they are 480 000.
- **`ScatterRing`**: each class has squares of its own around the eye, an eighth of its reach, so a flight changes few at once. `ScatterSquare.run` counts the places on the executor, one node of the scene for each model; the loop stands what is ready, 4000 things in a frame at most. They come 0.6 of a side ahead of where they are seen and
  stay 0.35 longer.
- **The tables of the scene are lengthened when a wood is made**, `scene.reserve`: doubling as they fill took 2 to 9 ms of a frame each time.

## 8. Plants
- **Grown by numbers** (`PlantGrower`): a trunk, boughs by the golden angle, twigs as squares with a picture. All versions come from one growing: they leave twigs out and make the others larger, by the number to the power of 0.38, which keeps what the crown covers. A spruce has long strips along each bough, two as a roof and one that hangs:
  a third of its boughs left out was seen as sectors without any, so its versions differ in segments first.
- **One picture for all of a plant** (`PlantAtlas`, 1024 × 2048): 32 views of the whole plant, bark, a bare twig, two twigs with their tips at the lower edge. So a material has one map, which rays read at the place of a vertex as they do for every other.
- **A twig is a hexagon around what is painted** (`PlantOutline`), 0.55 to 0.8 of its square, folded along its middle by the same corners. In a wood nearly all of what trees cost are pixels of leaves near the eye, and as many in the maps of the sun.
- **`PlantPainter`** draws with `Graphics2D`, colours and normals by the same strokes: each leaf has a lean of its own, or a twig is lit as the flat thing it is. Twigs with half of their leaves left out: a full one was a green patch at 20 m.
- **Normals of a crown** are between the way out of the crown and the way out of the clump, so it is round in the light and still has lumps. The colour of a vertex is how much light comes there, less inside and below. Near the eye a twig is folded along its middle, and fades where it is seen by its edge.
- **The far picture** (`PlantView`, a rasteriser on the processor, 3 × 3 samples a texel): 8 turns by 4 heights of the eye, 25° apart, 128 × 256 texels each, colours and normals; what stands behind its neighbours is darker, for this picture has no shadow on itself. The shader blends the four nearest, quickly, for a slow blend is two trees.
  It turns to the eye, and in a map of shadows to the light, behind the plant by half of its width, or it would lie in its own shadow.
- Its mesh is two crossed squares, seen as they are by rays alone: the shader turns the first and folds the second into its foot.
- **A sample on the edge of a triangle has a uv beyond it.** With bark next to the views, or the views next to the tips of twigs, that drew thin lines in the sky and a bright pixel at one tree in five from above: so the order of the atlas, where beyond each edge lies its own kind.
- **A trunk in the far picture** is 1.35 times as thick, and its alpha grows by 0.45 a mip: without it far pines hung in the air. A bare tree's falls by 0.18, or its twigs run together to brown lumps.
- **A picture has no shade of leaves on leaves**, which maps of shadows give near the eye: crowns were 1.2 to 1.8 times as light at noon and pines brown. So colours of the pictures are multiplied by half and half of the shade at the corner, bark by 0.55.
- **Leaves face all ways, a picture one**: under a sun alone far crowns had 1.2 to 1.7 of the light of near ones from its side and 0.4 against it, and a border was seen over a wood. A picture lets 0.45 of the light through in place of a leaf's 0.25: 0.95 to 1.3, and 0.42 (pine) to 0.58, the birch 1.7. Below the crown
  none, or trunks glow.
- **Versions** are off by 12, 30 and 90 mm, so 1440 lines switch at some 20, 45 and 130 m. The last at 60 was seen from above.
- **A wood is dark inside by the cover of the ground** (`skyUnderCrowns`): at the foot of trunks a quarter of the light of the sky is left, as to the ground and the grass there, all of it 11 m up. Without it leaves, trunks, stones and the floor had one light, and the eye, used to the shade, made a pale picture of it.
- **Gaps** in a wood, a sixth of its trees, by a noise of 26 m: the sun comes to the ground there. Without them there was none on it.
- Wind moves a plant by the square of the height, and a leaf by its place. Shadows stand still, `movesShadow = false`: else their maps would be drawn anew in each frame.

## 9. Water
- **One mesh goes with the eye** (`WaterMesh`), level for 10 km, then bent down as the planet is: it covers the horizon of the sky by less than 0.1°, 2 m up and 10 km up. Under water all is in the shader: the ground below is that of the windows, so the bottom, the shallows and the foam need no picture of depths.
- **It lies `swash` over the still water**, as high as waves run up a beach. Where the water has drawn back the shader paints the wet sand as the ground paints its own, so the edge goes to and fro and is nowhere that of a mesh.
- **Waves are 14 lengths in 5 ways** (`WaterWaves`), those that go with the wind, by the spectrum of Pierson and Moskowitz: none is a multiple of another, their phases are counted from a whole metre near the eye. A wind that turns lets some grow and others fall.
- **Trains alone look combed.** Noises of 410, 47 and 11 m make the long, the middle and the fine ones come in groups, and bend them. A wave goes from the normal over into roughness as it gets finer than a pixel, so far water shines wide: from one frame to the next rows at the horizon change by 0.2 to 0.5 of 255 beyond a steady motion.
- **The shore in the water is a camera**, `scene.mirrors.level`, chosen by `WaterLook.mirror`: `scene/DESIGN.md`, "Mirrors". It is drawn while water is in sight, which `WaterSight` asks of the land by 4 rays a frame and forgets after 120 frames; marching back from the water, a hill between is met in 9 heights, where `land.hit` cost 0.8 ms a frame.

| 1280 × 720, RTX 4080, ms of the frame | mirror of the sky | the world, a camera | by rays |
|---|---|---|---|
| a shore with a wood | 0.92 | 1.07 | 1.52 |

At 2560 × 1440, a shore under a wood 2 m up, the least of five: 1.98 without water, 1.8 with a sea of the sky alone, for it hides ground, 2.48 with the world.

**Rays were tried and not taken**: the dearest, and they see neither the ground nor the grass, which shaders move, so the wood stood over a sky; their edges were hard. A march through the windows of the ground was not built, for a camera sees all that stands for less than was feared.

## 10. All in one
- **`Nature` is its parts and one `follow`**, and no more than who makes them one by one has, to the bit. Bridges are among them, for they cost nothing where a land has none. The parts are public, so nothing is said twice; what each may look like is one value, `NatureLook`, for the menu of a player and for a line in a file. A part is left out by `none`, not by null: it can come back between two frames.
- **A colour has one source**, the `GroundLook`: grass, stones and the bottom of the water take theirs from it while their own is null, by `GroundWindows.look`, so an autumn is one value and the end of the grass is not seen. A stone that lies on no `Ground` has `GroundLook.usual`.
- `Stones` keeps the old ones until those of a new look are counted.
- **Greens** are those of life, turf 0.046, 0.090, 0.026: it was 0.064, 0.098, 0.026, the tips of blades up to 1.8 times as red as that and the light through them yellow, which in full sun was near to neon. Blades differ from the ground by 0.8 to 1.2 now, and more in brightness than in hue. A blue of 0.030 with a red of 0.050 was grey.

## 11. Measured
**The loop**, ms of `ground.follow` by the clock, a flight at 100 m/s over an island with a road, 1200 frames at 60 a second (`flightBenchmark`); the aim was no frame longer than 2 ms, the prototype had up to 25:

| | RTX 4080, 32 threads: mean, 99 of 100, worst | Steam Deck, two runs: mean, 99 of 100, worst |
|---|---|---|
| 6 m up | 0.08, 0.19, 0.25 | 0.14, 0.26, 0.51 |
| 60 m up | 0.12, 0.32, 1.10 | 0.17, 0.34, 2.21, one frame of 2400, else 0.4 |
| 300 m up | 0.10, 0.16, 1.06 | 0.22, 0.37, 1.66 |

- That one frame came half a second after the start, while the JVM was compiling. With all cores taken by other work the clock had 5.9 ms once, of them 4.8 without a core; the thread itself never worked longer than 1.8.
- The finest cells had 95 % of their reach on average at 6 m up, 92 % on the Deck; at 60 m 61 % and 46 %. Everything is there 1 to 1.2 s after the start, 1.9 on the Deck.
- Heights for the sphere of a new patch come from the windows: asked of the land they took up to 4.6 ms in a frame of the Deck.
- A question: `height` with two roads 0.3 µs, `at` 1.7, `hit` 7 within 20 m and 35 within 500 (`landBenchmark`).

**The card**, 1280 × 720, ms of the whole frame with sky and clouds, and of its colour pass (`tools/bench times`):

| | RTX 4080 | Steam Deck |
|---|---|---|
| `ground-hills` | 0.69, 0.27 | 10.1, 5.3 |
| `ground-road` | 0.77, 0.33 | 11.9, 6.9 |
| `ground-from-above` | 0.71, 0.25 | 10.8, 5.7 |

**Woods**, ms of the whole frame with them and without:

| | RTX 4080, 1280 × 720 | RTX 4080, 2560 × 1440, the example with grass | Steam Deck, 1280 × 720 |
|---|---|---|---|
| inside | 1.016, 0.78 | 4.3, 2.1: sun 1.05, depth 1.1, colour 1.4 of the first | 15.4, 12.1 |
| edge | 1.02 | 3.5, 2.4 | 15.3 |
| from above | 0.90, 0.73 | 1.9, 1.5 | 12.7, 10.7 |

- The prototype added 0.5 at 2560 × 1440 inside, with thinner woods and no wood at the eye.
- Inside at 2560 × 1440: squares in place of hexagons 0.9 ms more, the mean of six frames, twice in turns; versions off by 22 and 55 mm 0.4 to 0.6 more. Discarding all leaves saves nothing: they hide what is behind.
- **The loop**, ground, grass, woods and stones together at 100 m/s, 104 618 objects: 6 m up 0.25 on average, 0.66 for 99 of 100, 0.96 at worst; 60 m up 0.20, 0.57, 1.48. By the clock 8 of 2400 frames were longer than 2, waiting for a core on a busy machine. All is there 1.05 s after the start, once the plants are in the cache.
- A kind and shape is grown once, 0.5 to 1.6 s of a core.

**Grass**, the example `landscape` from a man's height over a meadow with a road, ms of the whole frame, of them depth and colour; the least of three runs on the RTX 4080, with a little other load, two runs alike on the Deck:

| | RTX 4080, 2560 × 1440 | Steam Deck, 1280 × 800 |
|---|---|---|
| no grass | 1.6 to 1.7, 0.1, 1.0 | 15.3, 0.6, 8.4 |
| blades | 2.4, 0.2, 1.6; 1.0 M triangles | 19.4, 1.7, 11.5; 0.63 M triangles |
| half as dense | | 17.4, 1.2, 10.1 |
| to 45 m | | 18.9, 1.6, 11.1 |
| cards | 1.8 to 1.9, 0.3, 1.1 | 16.9, 2.4, 8.5 |

The prototype added 1.0 and 8.9 ms, its colours counted in each pixel. Tried, on the Deck for the most part:
- blades of 1.3, 1.8, 2.1 and 2.4 pixels at the foot: 1.7 ms from 1.8 to 2.4, and so much steadier when the eye moves: the second difference of three frames, 30 to 50 m away, is 3.6, 2.6 and 2.0 of 255 for 1.3, 1.8 and 2.4. At 2.4 they look like leaves of maize;
- fewer of them far off, the power of the distance 2.2 for 1.7: 1.4 ms less, and a dark band at 20 m where the ground shows;
- without the light that comes through 1.1 ms less, without the glance of a blade 0.35: a meadow against a low sun lives by them. All its light is 2.5;
- the loop: 0.07 ms a frame on average, 99 of 100 within 0.21, at 100 m/s, 6 m up.

Where the colour pass goes on the Deck, on its dearest stand, rock and meadow at a low angle, 8.7 ms: **5.6 stay when the ground is of one colour**, the light of the engine. Less by pictures 1.3, noises 1.0, windows 0.6, the second size of turf 0.4, rock 0.1.
No part is dear by itself, so the look keeps them all. Tried there and not taken:
- pictures with an anisotropy of 4 or 2 at most: 0.3 ms, for a blurred meadow;
- noises without anisotropy, and a narrower band where two windows are mixed: nothing.

**A plain look**, the Deck at 1280 × 800, the mean of 240 frames by a sun that moves (`landscapeBenchmark`), at the edge of a wood; one frame is no measure, for clouds and maps of the sun are drawn by pieces, in some frames and not in others:

| | ms |
|---|---|
| as it is | 22.2: colour 10.8, depth 4.4, clouds 3.9, maps of the sun 0.9, glare 0.8 |
| `GroundLook.isPlain` | 0.2 to 0.7 less, the most over an open meadow |
| cards in place of blades | 3.1 less; blades half as dense to 45 m 2.4 to 2.7 less, and they are blades: taken |
| 2 samples; `Tent5`; `lodPixels = 2` | 2.1; 1.0; 1.6 less, of the last 0.2 where no tree is near |
| `CloudsDetail.light` | 3.0 less |
| trees to 1500 m in place of 5000 | 0.3 less: not taken |
| maps of the sun of 1024 | 1.2 less, by `AppQuality.Light` |
| all of them | 11.4, 95 of 100 frames within 12.8 |

In a window over its display of 90 Hz, 1200 frames on the way at 2, 5, 20 and 50 m/s: 88 to 92 a second, 99 of 100 within 16.1 ms, none over 20. As it is 44 at 20 m/s.
**The Deck lowers its clock when the card has time to spare**, by a third: `glare/filled`, the same work in each frame, tells by which clock a number was.

**A land is as high as it is.** The sun's maps are drawn anew the more often the higher all is that casts (`light/DESIGN.md`, "The sun turns by steps"). Patches that are hidden 20 km down and the room of 12 cells in the box of a patch were taken for heights, 21.5 km in all: a whole map was drawn in every frame,
0.33 ms on the RTX 4080. So what is hidden is smaller than a millimetre, which `CasterHeights` leaves out, and the ground is of `VertexMovement.givesHeight`: 0.4 km, 0.06 ms, by the same steps of half a texel. Longer steps, of 4 texels, would save 0.6 to 0.9 more on the Deck and were not taken: a shadow would go by 4 texels at once. By an eye that stands, 960 × 540, at ten and a clock of 36, at most 171 pixels change by over a tenth from one frame to the next; with a thing 20 km down, as before, 235.

Openness counted in 16 directions in place of the few it has: no difference to see.

## 12. Roads
- **The line** (`RoadCurve`): from point to point a polynomial of the fifth degree, with a heading and a curvature at each point that both sides share. The turn at a point is shared out to its two chords by 1 / √ of their lengths, so the longer one stays the straighter; the curvature is the geometric mean of those of the two
  arcs that leave the point so. Tried, by the least radius and the greatest change of `v² / R` in 2 m of way at 20 m/s:

| | the ring of `README.md` | six uneven points | a serpentine, 150 m and 24 m by turns |
|---|---|---|---|
| Catmull and Rom, as it was | 48 m, 2.1 m/s² | 3 m, 82 | 6 m |
| arcs of circles through three points, over into one another by cos² (C. Yuksel, 2020) | 130, 0.1 | 21, 3.9 | **its turns cross each other**: an arc over a long and a short chord leaves the long one by 80°, and a block of 200 × 60 m becomes a circle |
| this | 86, 0.23 | 13, 8.7 | 12, half of 24 |

  It leaves the chords, and so the roads of before, by less than the arcs do. Shares by the length itself make bends tighter by 15 %, equal shares let straight pieces bulge by 20 m.
- **It is laid once**, in points 2 m apart, closer where they would be over 2 cm off a tight bend: at 6 m the painted lines had corners, and `height` is 7 % quicker, no more. Squares of 48 m know the segments that are near, so a place far from all roads costs one look into a table. It reads x and z from an array of
  numbers: by points `nearest` was three times slower once the JVM had compiled it for places far from the road, where trees are asked for. A place on the line is one number, the segment and the share of it, for a pair would be garbage in each question.
- **Heights along a road** are the mean of 2 `bank` to both sides, three times over. A bridge is made straight before that, or the valley under it would pull its ends down. Where it lies on an earlier road it has the height of that and its lean, and what this is off by fades within 2 `bank` (`AlongRoad.joined`): pinned
  points alone had a step at the edge of the earlier road.
- **Without `autoHeight` nothing is evened** (`RoadProfile`): between two given heights the grade is constant, with a parabola at both ends to the grade at the point, of 300 m of radius or a third of the span. The grade at a point is that of Fritsch and Carlson, so a road never goes over
  a crest that was given; the price is a climb up to 1.5 times as steep as from point to point where points are near one another. Not taken: the spline of the line, which swings over a point beside a steep one; one cubic from point to point, which makes a long climb an S.
- **Tilt is a slope to the side in the height of the land**, so normals, wheels and the ground have it with nothing more. By a speed it follows the curvature, evened by a second of way, twice.
- **A bank gets wider with the height, not steeper**, 3 m a metre: at 2.25, 34°, rock came through the turf in spots. Each piece knows its own widest bank, and so the squares that have to know it: with one width for a whole road that somewhere cuts through a mountain `height` took 0.51 µs in place of 0.45.
- **Beside a road its height is that of all its pieces near by** (`beside`), by the square of `(bank - far) / far` from the edge: there the nearest alone counts, at the end of its bank none. By the nearest piece alone there was a step half way between two turns, 4 m at 24 m apart on a slope of 14°.
- `height` over an island with two roads takes 0.45 µs where it took 0.42 before the banks were so, `at` 2.2 as before, `hit` 10 within 20 m and 48 within 500 where they were 8 and 38 (`landBenchmark`, a machine with other work).
- The width is not told to the shader: it is what is between the metres from the middle and those from the edge, rounded to 1/16 m, for both are floats of 16 bits.
- **Things beside a road** ask the line, not a drawn picture: a place on the road from its heights and its lean, one beside it from `levelled`, for another turn may be nearer there. To the left is evened over the corners between segments, or a rail in a bend had a step in its direction each 2 m.
- **What is swept is sheared, not turned** (`SweptMesh`): uprights stay upright, and the width goes up with the lean, so a kerb lies on a leaning edge and a wall does not fall over. It takes the points of the line as its outlines, so in a bend it is as fine as the painted road, and pieces of 100 m are parts of one node, whose common edges the import keeps.
- **A bridge is pieces of its road that are no ground** (`RoadLine.isDeck`). `nearestOnGround` does not know them, so a road below a bridge of the same line stays a road; `nearest` does.
- **Its banks**: from the end the road's height falls under the deck by 2.25 m a metre to all sides, 4 m of it at least and 70 % of the bridge at most. Not refused when that is too short: a point dragged in an editor would end the program. Both banks together lay 0.8 m over the valley in the middle, so each counts no farther than to its other end.
  Each sinks by the weighted mean of the pieces near by, as heights beside a road do: by the nearest piece alone there was a step of 0.48 m beside a bridge in a bend; now 8 cm.
- **The joint**: over 0.6 m the ground goes to 0.3 m under the deck, under a plate of steel. The deck's sheet goes on for 4 m, 3 cm under the ground, for where that is coarse. Over 24 valleys of three lands the ground is 0.3 m lower than the deck or more, and beside it no more than 0.13 m higher.
- **Cells of the ground that are 8 m wide and more** may reach from the hill beside a deck to the bank and lie across the road: by numbers in 9 of the 24 places, by 0.6 m at most; no picture had shown it. So windows of texels of 4 m and more hold the ground near a deck under it (`Land.drawnHeight`): none at 8 m, at 16 m 7 places where it was 14.
- **Deck and box are two surfaces, 0.25 m apart**, and keep their versions within 0.1 m: with 0.05 m and versions of any error the box came through the road, pale patches seen from 60 m.
- **One text for asphalt**, `asphalt.glsl`, of the ground and of the deck: at the place in the world and the metres from the middle, so grain and lines go on over the joint. Ruts of an earth road end before the boards.
- **The highest deck that is not over `y + 0.5`** is one rule for over, under and through. Boxes of 16 pieces keep far bridges cheap: on one `floor` takes 0.82 µs where `height` takes 0.25, beside its road 0.45 and 0.24.
- `land.line` is a `RoadLine` that is in no list of the land. A class of its own would have had `length`, `point`, `place`, `places` and `swept` again.
