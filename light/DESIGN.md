# prostor-light: how it is made

For who changes the module; who uses it reads `README.md`. A module of its own, for what it takes from the scene (views to cull, what has moved, the light function) is then open to a program that makes shadows its own way.
Not built: a street of 1000 lamps in `bench` with 40 cars and one's own; section 9 has its numbers from a prototype.

## 1. Classes, and a frame by hand
| Class | What it is |
|---|---|
| `Lighting` | the lamps of a scene: finds their nodes, gives them numbers and a lens; `add`, `addPreciseBox`, `update`, `draw`, `drawFar` |
| `LightMaps` | the shadows around one viewpoint, by `LightSettings`: a `SunMaps`, a `LampMaps`, `PreciseBoxes`; makes them when there is something to draw and tells what is short |
| `ShadowFrustum` | what a map is for, to be told or drawn |
| `LampLighting`, `FrameLamps`, `LampList` | the `SceneLighting` of lamps; what a list knows of them; the struct that shaders begin from |
| `LampGrid` = `LampBlocks` + `LampCube`; `LampGridPair` | which lamps shine into a place, section 4; two of them, of which one is filled beside the loop |
| `LampGrids` | which grid a lamp of `Lighting` is in, of those that stand or that move |
| `LampMaps`, `LampMapRows` | which maps lamps have and when they are drawn; what shaders read of them |
| `PreciseBoxes`, `BoxTiles`, `BoxMap` | the boxes a viewpoint has; the room their maps share; one map, of the sun (`SunBoxes`) or a lamp (`LampBoxes`) |
| `LampRow`, `KeptRows`, `KeptNumbers`, `MapRowPlacer` | a lamp for the GPU; rows and numbers that stay there; the pass that writes places from the origin of the frame |
| `Beam`, `BeamPicture`, `BeamPictures`, `IesFile` | light by direction, its picture, the pictures on the card |
| `FarLamps` | points of lamps whose lens is too small, section 4 |
| `ShadowAtlas`, `ShadowTile`; `ShadowFilter`, `ShadowSampling` | pages of maps of lamps and boxes, one map; the filter, and what a shader reads of it; a text of the sun's penumbra is put into the shaders by `ProstorApp` |
| of `scene`: `ShadowCuller`, `ShadowDraws`, `ShadowMapOwner`, `ShadowMapCounts`, `ShadowImage` | which things are in which map, of all maps; the draws of one; who is told what did not fit; what each has drawn; a square of depths |
| `LightGlsl`, `LightNumbers` | all pieces, each with what it is for; numbers that the code and the shaders have alike, as constants of GLSL |

**What a program holds, gives or gets is in `light` itself**: for a frame by hand `FrameLamps` with `LampGrid`, `LampVolume` and `LampRow`, `BeamPictures`, `SunMaps`, `LampMaps` with `LampMapsReport` and `MapRowPlacer`, `PreciseBoxes`, `ShadowSampling`. Below it is how it is made, `private[light]`:
`lamp`, where lamps shine and their rows; `shadow`, maps of lamps and boxes, those of the sun too, and what maps have in common; `sun`, its levels. `shadow` stands on `lamp`, `sun` on `shadow`, none the other way. An object that an `inline` names from another package is public, as `PackedAreas` and `SunLevelRow` are:
for one that is `private[light]` Scala 3.9 calls the package as if it were a class ("mocking up superclass for module class sun"), and that fails first when it runs.

`ProstorApp` is written with these calls and no others, and each has a part to be replaced one step lower, sections 3 and 4.
```scala
val scene = scope(new Scene(glsl, environment, formats, lods, lighting = LampLighting))
val lights = scope(new Lighting(glsl, scene))                     // the lamps, their grid, beams and far points; `app.lights` is one
val maps = scope(new LightMaps(lights, LightSettings()))          // shadows around one viewpoint; a pane of an editor has its own
…
lights.update()                                                   // once a frame: nodes that have come, moved and gone
val seen = scene.select(list, viewpoint)
val light = lights.draw(list, seen, maps)                         // plans, culls and draws the maps, lays the grid
environments.drawLit(list, light.address)                         // an EnvironmentStack: smoke in the air
scene.mirrors.draw(list, seen, picture, light)(lights.drawFar(list, _))
val draws = scene.prepass(list, seen, picture)
scene.opaque(list, draws, light)
lights.drawFar(list, draws)                                       // after what is opaque, before glass
scene.blended(list, draws, light)
```
It is what `LightingSuite` draws.

Lamps that have moved, or were lit, within a second are in a grid of their own (`lamps.moving`, section 4), so one that blinks or a car at a crossing builds nothing anew.

**Ten thousand lamps that stand cost the loop 0.2 to 0.3 ms a frame, at 80 m/s too, and 1.7 in the frame of a jump by 1500 m** (`ComingLampsBenchmark`, all with shadows, 128 MB). The frame in which a thousand of them come or go takes
0.5 when the JVM has compiled it all, after some 80 such frames, 2.1 after 30 and 3.7 after 12. With the grid filled in the loop and all rows written for each list they stood for 1.6, and came for 11.3 after 12:
- The `executor` of `Lighting`, that of the app in a `ProstorApp`, fills a second grid (`LampGridPair`), which takes the place of the first between two lists. If no thread is free for 60 lists the loop does it.
  Without an executor, and in a run that is to be the same twice, all is done at once.
- **A lamp shines in the frame in which it is lit, comes or is added**: headlights, a brake, a flash of three frames. Till the grid is there it is among those that move. Only a mass is late, the lamps of a node at over 200 places and
  what is more than 200 at once, so a street may be. One that stood and is put elsewhere, 2 m or more or turned, gets another number, for the grid
  still has the old one there: `lights.nameOf` knows whose a number is.
- **A lamp is never in both grids, or it would shine twice**: one that begins to move, or comes to rest, stays in the grid it is in until the other one is there. `FrameLamps.still` is another object then: ask for it anew.
- **What shaders read stays on the GPU** (`KeptRows`, `KeptNumbers`): the rows of lamps and maps that have changed are sent, and the numbers of a grid when it is another one. So a row has nothing of a frame in it, and
  who changes what a row is made of says so: `RowsCheck` finds who has not. Nobody declares that a bracket reads them, so a list that has them and is to have others, for a second viewpoint, takes a copy of its own.
- **`lamp_shadow` has no register to spare on the 4080**: the place of a map comes to it as metres from the origin of the frame, which a pass
  (`MapRowPlacer`, 0.003 ms in the scenes of `bench`, 0.02 to 0.03 for ten thousand lamps) writes into the rows, two a lamp. As whole metres and the rest, as other rows have it, it made scenes with lamps 5 to 17 % slower, and `glass`
  without a lamp 50 %; by an anchor every 1024 m, in the list or out of the origin, the pass of the pixels 11 % slower with lamps and 18 % with smoke. The loop would write all rows at each metre of the way.
- Rows are not sent by `RecordChanges` of the scene: each bracket that reads lamps would have to declare it, and the first lamp would wait for a shader.
- `LampMaps.plan` goes through arrays by number (`LampColumns`), and looks at a lamp itself when something has happened to it.

## 2. The filter
**Every pixel compares all texels under a tent of 7×7, by 16 taps of the hardware (Castaño, 2013). No noise.** It is row C of the table and the default; which filter is a setting of the program.
ms are over the same picture without shadows, MSAA 4; "boils" is how many pixels a frame of 960×600 jump by more than 8 of 255 against the same motion with an exact shadow.

| | Deck 1280×800: sun, lamps of a street | 4080 2560×1440: lamps | boils: a walk by the sun, a car under lamps | |
|---|---|---|---|---|
| A, 2×2 of the hardware | 0.22, 0.9 | 0.15 | 2229, 773 | teeth |
| B, tent 5×5, 9 taps | 0.40, 1.9 | 0.21 | 236, 273 | the cheaper setting |
| **C, tent 7×7, 16 taps** | 0.55, 2.8 | 0.26 | **126, 239** | the softest, wider than the true edge near a contact |
| D, 8×8 texels, as wide as the blocker asks | 1.80, 6.9 | 0.65 | 1604, 452 | sharp at a contact, the teeth of texels come back there |
| E, 16+16 taps turned by the pixel | 1.36, – | – | 1638, 465 | |
| F, the same turned by the texel | 1.39, – | – | 1637, 471 | |
| G, four moments, blurred | 0.23 and the blur | – | not measured | 8 bytes a texel; thin shadows fade, light leaks |

- **Softness is chosen by the texel**, so it takes texels small enough: see the sizes below. A true penumbra wider than 3 texels is drawn too sharp by it.
- **The penumbra of the sun**, `ShadowFilter.Penumbra`, off by default (`penumbra.glsl`). 16 comparisons in a spiral as wide as the widest penumbra of a place find what is nearer to the light, and a gather at each the nearest of its four depths: if there is none it is lit, and that is all.
  The mean of the depths gives the radius `r = 0.00465 · way / texel`, 2 to 15 texels, and `4r²` comparisons on a disc of it, 32 at most, the share. **No grain**: both spirals stand still, for all pixels alike. The weights between texels in the search and those 2 texels at least keep the teeth of D away.
  Against 256 rays into the disc of the sun (`PenumbraBenchmark`; "jump" is places of 100 000 that jump by over 3 % more than the rays do, by half a texel a frame), and ms of a frame on the 4080:

  | | error, tent 7×7, penumbra | jump | | ms, tent 7×7, penumbra |
  |---|---|---|---|---|
  | a house of 10 m, a post, a kerb | 0.046, **0.015** | 1487, 1157 | `street`, 1280×800; 7680×1440 | 0.82, 0.90; 2.9, 3.8 |
  | the post where it meets the shadow of the roof | 0.112, **0.052** | 2772, 1982 | `town`, 960×600; 7680×1440 | 0.17, 0.24; 1.18, 1.58 |
  | leaves 2.5 to 6 m up | 0.029, **0.013** | 2005, 1661 | `drive`, 1280×800 | 0.46, 0.53 |
  | what casts in a cabin, in a precise box | 0.038, 0.031 | 1775, 1480 | `sun-cabin`, 2560×1600 | 1.14, 1.32 |

  These ms, and those of the Deck, are of a search that took all four depths of a gather: what came after is below.
  On the Deck `street` 8.4 → 11.6 ms, `town` 2.6 → 3.9, `drive` 4.1 → 5.5. At 24 places of `street` the light is off by 0.12 % of the brightest in the mean, by the tent 0.25, against 96 suns in the disc.

  - **It is a text of its own**, which takes the place of `sun_filter` by the settings. As a branch in the common shader, switched off, it took 4 % of the frame of `street`, 6 of `street-shadows`, 9 of `lamps-cabin`, 25 of `town`: the shader of a surface has no register to spare.
  - **A thing in the penumbra of another**: by the plain mean of the depths a post grew thin where it came into the penumbra of a roof. So a tap of the search counts by how near its penumbra comes to the place, and by one over the square of that penumbra, the near before the far:
    the error there 0.063 → 0.053, among leaves 0.019 → 0.012, for 2 % of the frame of `street`. By each texel in place of each tap it was no better and took 9 to 16 % of the frame of three displays.
    What is left is a thin rim of too much light, up to half a penumbra wide; a second disc for the near one would mend it, for 32 taps more.
  - **Dots in a spot of light smaller than the disc**: 32 taps of 2×2 texels do not cover 700. With up to 60 for the widest they stay.
  - **Where its time goes** (2026-12-26, three displays of 7680×1440 from the seat of a car, the 4080, by turns, ±0.01): it took 1.28 ms more than `Tent7` of a frame of 5.75 at noon, 1.32 with a low sun, 0.83 in `street-penumbra-three`:
    0.14 its text alone, where nobody runs it, some 0.6 the search, 0.5 the taps after it. Now 0.30 and 0.26 of the first two are spared, 0.18 and 0.14 of it by fewer taps on a narrow disc, the rest by one comparison and the nearest of four depths
    in place of the weight of each of the four; in the third it is the same within 0.04. The width of the search costs nothing: 5 texels in place of 15 spare 0.02.
  - **In the umbra there is no early end.** That all 16 taps of the search are dark proves nothing: the end spared 0.19 and tore pieces out of spots of light smaller than the disc, the sun through a crown (`crown` of `PenumbraBenchmark`, 1850 jumps for 1104).
    With half of the taps on the disc asked too it spares 0 to 0.07 and still tears a spot of 3 texels: a test holds that.
  - Tried and dearer: 16 comparisons first and the depths only where one of them is dark, +0.1 to +0.2, and no less with their results kept in 4 numbers; a branch around the sums of a tap, +0.04 to +0.29; one call of the filter for boxes and levels, ±0.05.
    As cheap and wrong: the depth by one linear tap. Where what lies behind the edge is far below, it comes out too deep and the edge has steps of a tenth of the light. `3r²` taps show grain among leaves, `6r²` spare nothing.
  - The search finds an edge by 16 taps, so the rim of the widest penumbra begins with a step of up to a tenth of the light.
  - More of a map is read, 16 texels past a place, not 4: `ShadowFilter.reach` keeps so much room around what moves and at the end of a level.
- **The price of C: thin things pale.** What is thinner than 4 texels never gets to full shadow: a post of 8 cm is dark within 12 m, by the kernel half dark to 36 m and a fifth beyond. D and E keep it a level longer.
- **Bias is not tuned by scene**; `ShadowBias` is there for a model with thin or one-sided walls. Each tap is compared with the plane of the triangle (not of the interpolated normal), at that one of its four texels where the plane is nearest to the light: so no plane casts on
  itself. To that come 0.35 of a texel, 1.5 steps of depth and 0.05 of the slope's length. The slope is cut at 100 texels a texel along x and y, where a plane gets a hundredth of the light. An inner corner has a dark line
  of up to 3 texels.
- **Tried and worse**: the plane at the tap itself and half of |x| + |y| of the slope, cut at 12 texels a texel. A wall with the sun at 3 to 12° to it had stripes: of a picture of a million pixels up to 108 000 were wrong
  by 2×2 at a texel of 2 cm and 186 000 by a tent 7×7 at 6 cm; now 9000 and 59 000, the edges of shadows.
  The rule of now makes up to 17 % more pixels boil. "Boils" in the table is of the older one.
- **`ShadowPlace.within` is a tile, or a level of the sun around its middle**: a tap never reads past it, the last texel stands for those beyond. These clamps are 0.07 ms of the 0.55 on the Deck; a margin
  around each tile would cost a tile of 64² an eighth of its side.
- **A filter is made of `litTap` of `shadow_tap`**, a tap with its bias; `shadow_filter` and `penumbra` stand on it, and one of your own may.
- **D16 everywhere**, a half of the memory and equal in time. In a map of the sun a step is a quarter of a texel: it is 16 384 texels deep, eight times its width. That of a lamp begins at 1/120 of its reach, not nearer than
  0.25 m, and a step comes to a texel or so at the far end (tried at 1/30: a quarter; that near side is 6 m for a headlight and flattens who stands before it).
  What is nearer to the light is pressed onto the near side (`depthClamp`) and still casts.

## 3. The sun
`SunMaps(scene, SunShadows())` is what is kept around one viewpoint. The scene is `prepare`d for `ShadowImage.formats`; in each list
```scala
val seen = scene.select(list, viewpoint)
val maps = culler.begin(list, seen)
sun.plan(list, seen, maps)
culler.cull(list, maps)
sun.draw(list)
sun.write(list, seen)
lamps.write(list, viewpoint, count = 0, sun = sun)(…)                         // null: no shadows, in this list
```
- **Seven square levels around the viewpoint, each `ratio`, three, times as wide**: half sides 12, 36, 108, 324, 972, 2916, 8748 m, texels from 1.2 cm to 8.5 m, 2048² each. At its near edge a level has 7 pixels
  of 0.4 mrad a texel, 2 on the Deck at a field of view of 1 rad. A pixel takes the finest that holds it, over the last tenth of its width, `band`, mixed with the next.
- **What stood still is not drawn again.** A level is a torus across the light: it moves by blocks of 64 texels and only the strip that came in is drawn, one or two a frame at 100 km/h.
- **Begun anew, by pieces.** Two things need the whole level: the sun has turned, or the viewpoint has gone one width of it along the light, when the depth runs out (the first level each second for a car that drives
  towards a low sun, the third every 8 s). It is drawn into a spare image, 1/8 a frame, and takes the old one's place with its last piece; the spare serves one level at a time, the one that has
  waited the longest: with the finest first a quick sun starves the far ones. A sun so quick that this is too slow gets more pieces a frame, a whole map at most, of one level after another. Whole in one frame are the first maps, those of another light, of a sun that jumps by over 0.05 rad, and those after a list that was given up.
  - **The spare follows the eye while it is drawn**, as a level does: where pieces are drawn already, what comes in goes with the next one. A shader counts on a map around the eye of its frame (`SunLevel.reach`); one that stood where the eye was 8 frames ago, 5 m at 40 m/s,
    gave for one frame the texels of its other side, a dark streak along the border of a level when the eye went away from the sun. One out of its depth, after a cut of the eye, is begun anew. At 125 km/h over a town with 6000 trees the frame of the change took 23 to 30 µs before and after on the 4080, a piece up to 45;
    to follow only in that frame took 1 to 3 µs more there.
- **The sun turns by steps**, those that shift by half a texel the shadow of the tallest thing: the way from what casts to its shadow is the span of heights of all that casts by the sine of the sun, 30 m at least. For that way by a real clock
  a step is 3 s for the first level, 72 s for the fourth. The span is that of boxes, or of places alone where a shader gives the heights (`VertexMovement.givesHeight`), without what is smaller than a millimetre, `CasterTrack.heights`, 1024 things looked at a frame and only while the sun turns; by balls a level field of 800 m would be 1130 m high.
  With a day in a minute levels lag, and `SunMaps.lag` tells by how much. The cosine is by the true sun. A precise box has steps for what is in it alone: the shadow of a hill goes through a cabin that stands by jumps.
  - **With 30 m for every scene the shadows of hills jumped** (`islands` at 17:27, the sun 8° high, its clock 36 times as fast, ridges 2 km and more from their shadows): the levels of 324, 972 and 2916 m every 2, 6 and 18 s, by 10, 32 and 95 m; by a real clock
    as far, 36 times rarer. Pixels of 960×540 that change by over 10 % in one frame: 18 500 in the worst of 600 frames then, 1130 now, 80 if all levels are drawn anew in each frame. An edge now goes by about half a texel of its level.
  - **Texels turn around the eye**, not around the zero of the world (`SunMap.place`), until all is drawn at once, which depends on nothing before it: a step of the sun moves the grid by itself times the way to where it turns, so at every step edges near by fell on other texels. By a real clock, among houses under a hill,
    1340 pixels a frame changed by over 3 % with short steps around zero, 40 around the eye.
  - The price in `islands`, 2560×1440 on the 4080: the maps 0.017 → 0.060 ms a frame by the clock of 36, 0 → 0.02 by a real one, and up to 0.1 of the CPU; by a sun that stands nothing. All seven maps in each frame are 0.68. Where all is within 30 m of its shadow the steps are those of before.
- **Moving things apart**: the four nearest levels have a second layer, what is shown. Rectangles where something moves, or did a frame ago, are copied from the still one and moving things are drawn over:
  a car is 400² texels of the first level, 0.04 ms to copy on the Deck. In the farther levels a thing is still and its rectangle is drawn anew when it has gone by half a texel.
- **"Moving"** is told by the scene (`CasterTrack`): a pose or live vertices that have changed in the last 60 frames. To begin or to end costs a rectangle of the still layer, as do `add`, `remove`, `show`, another
  version or material. What sways by a `VertexMovement` moves, or is still if its type says `movesShadow = false`: 3500 trees would be the whole forest drawn each frame. (The first design had it move in the first level alone:
  the maps cannot tell a flag from a forest, the program can.)
- **A map is known by blocks of 64 texels**: stale ones are covered by at most 16 rectangles, more are joined and some blocks are drawn for nothing. No budget puts them off: a car would leave its shadow behind.
  40 cars in a row need 5 rectangles; scattered over 700×1100 m they are joined, 208 blocks of the fifth level in place of 46 in 29 rectangles: on the Deck 0.07 ms more of the GPU, 0.4 ms less of the CPU, which
  culls and records each rectangle. What moves in the farther levels waits until the fastest of it has gone half a texel;
  a thing that turns in its place counts for a sixteenth of its radius.
- **Parts within a larger one before them are not marked** (`OuterBall`): of the 51 of a car 6 are left. For 40 cars it is a half of the time of the CPU, so give a thing its hull first.
- A place in the air has no triangle, so no bias: within 4 texels of the ground it is partly in the shadow of the ground.
- One light casts, `lights(0)`, the brightest by `Illuminance.luminance` as `Environment.lights` promises, at night the moon; the others shine without shadows. Nobody here looks for the brightest again: by another rule smoke, whose `airSunShare` is of the first light, had none. One weaker than `leastLux` does not: then `LampList.sunLight` is −1 as if there were no maps, the maps stay and are drawn anew at once
  when a light casts again. It is a number and not a word about the moon, for a light of the sky has no name here; the sun is under 1 lx when all but its rim has set.
- **LODs are those `select` has chosen.** A strip is drawn when its things are far, so the version in a map may be coarser than on the screen later, by a texel at most: a finer level is there first.
  Where versions wait for structures of rays that would not hold, so the track tells of a thing that gets the one it has waited for (`scene/DESIGN.md`, "Versions that are ready").

## 4. Lamps
- **The grid** (`LampGrid`) is of the world, one for all views, and has two parts; a place asks the first that has it. `LampBlocks`: 256 × 64 × 256 m around the viewpoint, cells alike, found by one read. `LampCube`: a cube around all lamps, cut into
  4×4×4 cells, a cell of over 3 lamps again, and so on. A cone is tested as a cone, against the cube of a cell and not the ball around it.
  Cells within `LampVolume.beside`, 1.5 m, of a lamp have it whatever way it shines, for the air there: `town-three` 0.9 % dearer, 0.01 ms, `street-night-three` and `road-lamps` 0.5.
- **Near cells are of 4 m**, or of 8 and so on to 64, the smallest for which the lamps there find room: `LampGrid(room)`, 240 000 numbers, 1 MB. So a town of 30 m has 4 m, one of 63 m has 8 mostly, a stadium of 300 lamps of 200 m has 16.
  A cell of the cube is cut only if more than half of its lamps reach less far than its side. Lamps that all reach one place are not parted by cells: such a place costs what its lamps cost, and only a shorter reach helps.
- **What is built anew**: near, the blocks of 4×4×4 cells that a lamp shone or shines into, if its place, turn, reach or cone has changed, by `put` and `remove`, and those that come in as the viewpoint goes, 64 of 1024 each 16 m. The cube is built whole at any such change.
  **Colour, brightness, on and off build nothing**: they are in `LampRow`. Two grids, read one after another: `lamps.still` and `lamps.moving`, so headlights build only their own, which has room for 8000 numbers. A grid without lamps costs nothing.
- **What it takes**, one core, ms, the PC under load, the Deck idle:

  | | bytes, near cells | all lamps put anew | a drive at 30 m/s, a frame: mean, the worst of a hundred | the first 100 of them move |
  |---|---|---|---|---|
  | a town, 1000 of 30 m, balls | 873 KB, 4 m | 0.7, Deck 1.5 | 0.007 and 0.19, Deck 0.014 and 0.42 | 0.03, Deck 0.06 |
  | the same, 63 m | 1 MB, 8 m | 2.9, 4.1 | 0.003 and 0.14, 0.004 and 0.19 | 0.17, 0.30 |
  | ten towns, 10 000 of 30 m | 2.5 MB, 4 m | 7.4, 11.2 | 0.014 and 0.42, 0.020 and 0.60 | 0.05, 0.04 |
  | a stadium, 300 of 200 m | 355 KB, 16 m | 2.4, 3.6 | 0.009 and 0.12, 0.013 and 0.17 | 0.37, 0.57 |
  | a start of 40 cars, 80 of 200 m | 239 KB, 8 m; moving 24 KB, 32 m | 1.3, 1.9 | 0.005 and 0.03, 0.008 and 0.05 | 0.27, 0.41 |

  Where a part of a world is loaded among 10 000 lamps, 11 ms are too long for a frame: `Lighting` has it done by another thread (section 1), and a program with grids of its own may put another one into `lamps.still` between two lists.
  A grid of a program's own is copied whole for each list, but for a near part without lamps.
- **Against levels by distance**, 8 of 32×16×32 cells from 8 m on, the first design (decision 21), and against two cubes cut by number, the second. µs that lamps add to the pass of opaque things, the town, cones of 75°, MSAA 4. The first two of a row
  are of one run, the cubes of another, with the tests of cones and the numbers in cells of now:

  | | 4080, 7680×1440: now, levels | 2560×1440: now, levels; cubes | Deck, 1280×800 |
  |---|---|---|---|
  | 30 m: from the street | 109, 114 | 48, 51; 62 | 617, 678; 718 |
  | a road seen from 30 m | 160, 166 | 75, 75; 90 | 582, 683; 1072 |
  | the town from 700 m | 82, 164 | 73, 132; 85 | 887, 1591; 1031 |
  | from 2 km | 35, 152 | 29, 130; 32 | 81, 1044; 114 |
  | 63 m: from the street | 204, 289 | 80, 108; 145 | 916, 1061; 1466 |
  | a road seen from 30 m | 369, 467 | 130, 164; 172 | 1163, 1788; 1600 |
  | the town from 700 m | 160, 315 | 143, 265; 155 | 1368, 2793; 1494 |
  | from 2 km | 56, 208 | 50, 186; 52 | 293, 1838; 319 |

  The Deck's clock is not held, so its rows differ by up to 40 % from run to run: only the two of one run compare. In three runs of what is now it was never behind levels. The column of cubes is a later variant of those that were built first, which took 57, 78, 68, 20 and 143, 182, 151, 48 on the 4080, so from 2 km at 30 m they were 9 µs faster than what is now. Levels were ruined by long reaches too: the stadium 58 ms and 4.8 MB, the 40 cars 16 ms at every move.
- **Why two cubes lost near by**, lamps read by a pixel, where 1.33 shine, from the street, 30 and 63 m: cubes 2.45 and 7.8, levels 2.3 and 4.9, now 1.7 and 3.3. Their cells of 32 m were cut only when over 3 lamps were in one; the
  finest of 8 m ended 64 m from the viewer; a cell under the lamps took a wide cone in by the ball around it; and the number of lamps was one more read, now it is in the cell, as an empty grid is not walked. A near part whose
  cells are made by cutting is smaller, and was 7 to 19 % slower than this one on the Deck at 30 m.
- **The light** (`lamp_light`): each lamp of the cell gives `candela × (1 − (d / reach)⁴)² / (d² + its lens over π)`, the lux, to diffuse light and highlights; so a lens does not burn what stands at it. The highlight is widened by the lens, never brighter
  than the lens is. Opaque, cut-out and blended things take it alike, a pane from both sides. What a surface makes of it, that of a dry road too: `brdf` in `view/DESIGN.md`.
- **Trap: the pixels of a quad that nobody sees** (`gl_HelperInvocation`) seem to read garbage from buffers in llvmpipe: the process died in a walk by the cells until `lampLight` gave them nothing at once. A loop of one's own in a fragment shader had better do so too.
- **Light by direction is one GLSL function**, `candela(lamp, direction, width)`, for the light on surfaces, the glow of the lens and the far point; `width`, the radians a pixel takes up as seen from the lamp, chooses the mip. `Beam.window` has mips and shares of its peak, R16F or, with a colour, RGBA16F; the view of the first says its one number for red, green and blue, so there is one shader. It is sampled in the tangents of
  its sides, which are the nearest that four half floats in a `LampRow` can hold; `Beam.around` and `Beam.ofIes` make an octahedron of 65², without mips, for its folds would not meet in them. The side is odd, so a texel lies on the axis: with 64 the peak of a narrow beam is cut.
  A picture in colour is 8 bytes a texel in place of 2; one that lights a whole room is 0.8 % of the frame of `disco`, and those of one number cost what they did before there were colours.
- **The rainbow of a projector lens** (`ProjectorLens`): a strip of the lens at the height h, of 1, turns light by `bend` · h, and by k of that more for another wavelength, k = (n − n₅₄₉) / (n₅₄₉ − 1). So a cutoff is the mean over the strips of the same one, shifted: blue on both
  sides of it, over it what is seen. n of polycarbonate: n² − 1 = 1.4182 λ² / (λ² − 0.021304), µm (Sultanova, Kasarova, Nikolov, Acta Physica Polonica A 116, 585, 2009). One k for each channel, −0.0124, 0.0044, 0.0331, is fitted to the sum over
  all wavelengths of a light of 5000 K: 0.010, 0.009, 0.014 of the light off, root of the mean square within 0.8 degrees; by the hues of the primaries, 611, 549 and 464 nm, 0.012, 0.033, 0.051, and too much magenta. Two for each are not worth it: 0.004, 0.008, 0.013.
- **`LampRow`, 64 bytes a lamp**: whole metres and the rest, reach, the size of the lens along its three axes in 32 bits, candela by colour, the picture, the rotor of the pose in 4 × 16 bits, two numbers of the beam.

### Their shadows
`LampMaps(scene, placer, LampShadows())` is what is kept around one viewpoint; two viewpoints far apart have two, and one `MapRowPlacer(glsl)`, a program, does for all. The scene is `prepare`d for `ShadowImage.formats`; in each list
```scala
maps.except(number = 0, scene.groupOf(car))                 // the car casts no shadow in its headlamp; once
maps.mapScale(number = 0, scale = 2)                        // finer than others; 0: no shadows at all; once
…
val seen = scene.select(list, viewpoint)
val shadows = culler.begin(list, seen)                      // one for the sun and the lamps
maps.plan(list, seen, lamps, shadows)
culler.cull(list, shadows)
maps.draw(list)
maps.write(list, seen)
lamps.write(list, viewpoint, count, maps = maps)(…)         // null: no shadows, in this list
scene.mirrors.draw(list, seen, picture, lamps)()            // mirrors read the same maps, so they are drawn before
```
- **Every lamp has a map; its size falls with its distance**: 2048² nearer than 20 m, a half of the side for each doubling, 64² at least; a beam narrower than 90° takes a half of that. 1000 lamps of a town are 27 to 57 MB by
  where one stands. So there are no slots that lamps win and lose. A map is drawn anew when its size changes, and with it its LODs; for a quarter of a second both are read and mixed, for half the texels are
  twice the softness. Sizes change back 10 % farther than they came.
- **A map is one face** for a cone of up to 150°, in planes across its axis, so texels on a road are equal; a point is six faces, each of a size less.
- **Drawn anew is only what has changed**: the rectangle of the map that the ball of a thing covers, where it was and where it is, when it moved, came, went or changed its shape; and all of the map when its lamp moved. The CPU finds the maps by
  the grid. While all stands nothing is drawn. A stale map keeps the place it was drawn from: the shadow is late, never torn.
- **One tile for all, not a second one for what moves**, as a level of the sun has: that would cost 12 MB for the lamps of a street and a copy, which takes the Deck 1.04 ms for 2048² where solid things take 0.47 to draw anew.
- **`ShadowAtlas`: pages of 2048² D16**, 8 MB each, made when a tile needs one; tiles from 64² by the curve of Morton, each in the tightest place.
- **An atlas that has lived long has holes.** With sizes at random a tile finds no room when 88 % is taken, once in a hundred times at 53 %. Such a tile drives smaller ones out of the place where the fewest are, and they go elsewhere in the
  same frame. On a drive through a town by 24 to 64 MB a map in two frames has not the size it should, for one frame; none goes dark.
- **A lens casts no shadow in the light of any lamp**; `except` leaves out a group more, `scene.groupOf(node)`, which the culler of shadows compares with the group in `ObjectExtra`.
- **The map of a window** (`Beam.window`, `Beam.picture`) is its rectangle, in the axes of the lamp, with a scale and a middle for each direction (`LampWindow`, `LampMapRow`); that of a cone is the square around it, level with the world. The bias goes by the
  wider side of a texel. A low beam of 80 × 39 degrees that drives at 15 m/s and leans by 1.5 degrees, seen by the driver, 1024²; the error is that of the share of light against exact shadows, "jump" the pixels of 96 000 a frame that jump by over 3 % more than exact ones
  (`HeadlampBenchmark`):

  | | mm of a texel at 10, 25, 50 m: across; in height | error | jump |
  |---|---|---|---|
  | the square around it, as it was | 18, 45, 90; the same | 0.098 | 6752 |
  | its window, level with the world | 17, 42, 83; 7, 18, 35 | 0.064 | 3431 |
  | **its window, leaning with it** | the same | 0.064 | 3453 |
  | the same, 25 degrees high | 17, 42, 83; 4, 11, 22 | 0.057 | 3188 |
  | 40 × 10 degrees: a square; its window | 8, 20, 39; 7, 18, 36 and 2, 4, 9 | 0.060; 0.024 | 4129; 1647 |
  | `mapScale = 2`: the square; its window | 9, 23, 45; 8, 21, 42 and 3, 9, 17 | 0.065; 0.035 | 4834; 2041 |

  So texels that turn with the lamp crawl no more than level ones. **Tiles that are higher than wide, not built**: texels 1.6 times finer in height alone take 11 % of the error away, a tile twice as wide and high 46 %; and a lower window gives them for nothing.
  The window fills its tile, so a map of a headlamp takes 18 % more to draw; the shader of a surface 2 % more.
- **A lamp that shines all around may turn** and neither its maps nor the grid change (`LampVolume.coversAs`): its faces stand along the axes of the world. `disco`, a ball of spots that turns in a room with three pillars, is 0.25 ms in place of 0.30 with six maps drawn in each frame,
  and 0.13 less of the CPU. `Beam.around` that shines to over 150 degrees from its axis counts as one. A cone, a window or a half of a ball covers something else in each frame: its map is drawn as that of a headlamp that drives.
- **What it takes**, 1000 lamps of 30 m among 800 houses, 1920×1080, µs: the median and the worst of a hundred on the GPU, the median on the CPU of a machine under load. The first number of texels is by the budget of 16 million, the Deck has 6:

  | | faces and M texels a frame | 4080 | Deck |
  |---|---|---|---|
  | all stands | 0 | 0, 1; CPU 100 | 0, 0; CPU 201 |
  | 20 cars with 40 headlamps go by | 61 and 0.18 | 70, 90; 490 | 181, 791; 833 |
  | a drive at 30 m/s among them | 62 and 8.1; Deck 30 and 4.9, lamps up to 7 frames late | 126, 152; 540 | 448, 1012; 931 |
  | every map | 256 and 8.5 | 243, 271; 670 | 1571, 2951; 1480 |

  A headlamp that drives draws its whole map each frame: 1024² within 20 m.
- **What their light costs**, µs added to the pass of opaque things without lamps, cones of 75° and 30 m, MSAA 4: light, and to that shadows by a tent 7×7 (5×5):

  | | 4080, 7680×1440 | 2560×1440 | Deck, 1280×800 |
  |---|---|---|---|
  | from the street | 146, 163 (137) | 58, 74 (61) | 466, 1397 (1016) |
  | a road seen from 30 m | 279, 300 (256) | 95, 115 (97) | 624, 2036 (1505) |
  | the town from 700 m | 143, 124 (109) | 103, 100 (88) | 791, 2179 (1569) |
  | from 2 km | 52, 39 (35) | 44, 39 (34) | 318, 958 (654) |
- **Tiles of a page are drawn in one pass**, all emptied before the first draw: 128 of 64² with a plane in each are 0.07 ms on the Deck and 0.005 on the 4080, by a pass for each 0.49 and 0.16. One call copies all
  rectangles between two pages: 128 of 128² are 0.53 and 0.21 ms, by a call for each 1.02 and 0.28.
- **Culling is a pass of its own**, `ShadowCuller`, one over all maps of a frame, 256 at most: the lists of the displays have room for every object in every view, 6.4 MB a view at 100 000 objects, 200 MB for 32.
  Each 64 neighbours find what the maps see of them and take places by atomics. There is room for every object of the scene (`SceneLimits.objects`) in every map, the sun's first,
  up to 4 million places and 1 million commands, 36 MB a list: seven maps of the sun with 150 000 objects. Beyond that for as many commands as the owner was told of the map the last time and a quarter more.
  With 65 536 places for all, things at random cast no shadow for two frames. What did not fit is told, `isWhole = false`; the owner draws the map anew, and there is room then. The order of commands is not the same each time, which a depth does not show. Owners are told two
  lists later, not when the GPU is done: that is by the clock, and `bench` saw maps, bytes and memory differ from run to run.
  **What each map takes**: `culler.isCounting = true`, and `culler.counts` is what the last list has drawn that drew any and is done: "the sun, level 2, what stands still: 312 objects, 41 draws, 20,480 triangles",
  "lamp 17, face 3: …", map by map or piece by piece. The commands are read back for it; off, as at first, nothing is.

  | 100 000 things, ms | 1 map | 8 | 32 | 64 | 128 |
  |---|---|---|---|---|---|
  | Deck | 0.08 | 0.14 | 0.34 | 0.52 | 0.86 |
  | 4080 | 0.012 | 0.016 | 0.023 | 0.032 | 0.049 |

  Some hundred commands are in each map; two thirds of the time of 32 maps is the writing of them. To record the draws takes the CPU of the Deck 15 µs a map of 8 buckets, that of the PC 7.

### Lenses and far lamps
```scala
def glow(direction: Pga3dVector): Double = 4000 * direction.z * direction.z + 50

val bulb = Lamp(Beam.around(glow), LampColor.ofKelvin(3000), reach = 30)
val scene = scope(new Scene(glsl, environment, HdrPicture.formats(), new LodByError(pixels = 1), lighting = LampLighting))
val pictures = scope(new BeamPictures)
val farLamps = scope(new FarLamps(glsl, environment))
val lamps = new FrameLamps
val posts = scene.add(scene.load(post), places)
val lens = scene.lens(posts, lamp = 0)                      // the post i glows by the lamp i; how large what glows is
for (i <- 0 until posts.standCount) lamps.still.put(i, bulb, posts.inWorld(i).pose)   // again when it has moved; not put, it glows and lights nothing
…
lamps.write(list, viewpoint, posts.standCount)(i => LampRow.of(bulb, pictures(bulb.beam), posts.inWorld(i), lens))
val draws = scene.prepass(list, scene.select(list, viewpoint), picture)
scene.opaque(list, draws, lamps)
farLamps.draw(list, draws, lamps)                           // after what is opaque
```
It is run by `LightReadmeSuite`; `Lighting` says all of it for `add(lamp, node)`. For a lamp whose lens the scene does not draw, `SeenArea.ball(0.3)` or `disc`: metres across.

A glowing part smaller than a pixel flickers, and glare makes it plain; so it gives way to a point, smoothly.
- **The point**: candela towards the eye over the square of the distance and the solid angle of a pixel there, in cd/m², thinned by the air, **added** to the picture. A lamp of a hundredth of a pixel
  gives all its light, to 1 %. By solid angle it is the same on all displays, at any field of view and in mirrors.
- **It is divided among four pixels by place.** Pixels a frame that jump over 8 of 255, a night road with 108 lamps, 4 samples, glare on: the lens as it is 936, one pixel 401, four 136, nine 109. Of blocks
  of 8×8 that blink by over 3 % of white, halos that is: 9.9, 1.4, 0.2, 0.2. Nine cost no more and look blurred. That was the prototype; the module on a road of its own, `NightRoad`, 108 lamps, 6 m/s, by the lens of the scene: without points 973 and
  10.2, with them 90 and 0.01; at one sample a pixel 2956 and 32.9, 234 and 1.0. At 30 m/s what is left is near lamps that really move.
- **The change**: from 8 pixels across down to 4 the lens fades and the point grows, their shares make 1. From 4 down to 2, as in the numbers above,
  halos at one sample a pixel blink 3.7 times as often: samples miss 22 % rms of the light of a disc 2 pixels across, 8 % with four samples. The light of both is equal because the lens glows by `candela / area`, the area seen from the eye, never less than a tenth of the most.
- **The lens is what emits on the node of the lamp**, in whatever material: the vertex shader puts the light of the lamp in place of that of the material and leaves the texture of its emission, so no shader of a pixel, nor `lit` of a program,
  knows of lamps. Its colour of emission matters only where it is 0: a red lens lets no green out. The area is that of its triangles along the three axes of the node, found once by `load`, and between them the root of the sum of squares:
  true for a disc and a ball, a cube seen by its corner glows up to 1.7 times too bright, and its far point does not.
- **Two lamps in one lens**: the lens has the number of the first, and `LampList.nextInLens` leads from it to the others: it glows by the sum. Each has a far point of its own, and those lie one on another.
- **Hidden by samples**: the point is tested against the depth of each sample of its four pixels, 16 in all, 4 with one sample a pixel; it stands nearer than the lens by its width and two pixels, so
  its own lantern does not hide it. A twig dims it by parts.
- **After what is opaque, before glass**, so a windscreen darkens it. The fault: glass farther than the lamp darkens it too.
- **Cost**: two triangles a lamp in one draw, thrown away by the vertex shader; no culling pass is worth it. A half of the lamps behind the viewer, MSAA 4, ms:

  | | Deck, 1280×800: 1000, 10 000 | 4080, 2560×1440 |
  |---|---|---|
  | cones, clear air | 0.015, 0.089 | 0.002, 0.008 |
  | pictures of beams, clear air | 0.016, 0.111 | 0.004, 0.009 |
  | pictures, the air of `SkyEnvironment` | 0.025, 0.181 | 0.005, 0.012 |

  One sample a pixel saves next to nothing: it is all in the vertices.
- The meter and the glare read it as any light.

## 5. Precise boxes
`app.lights.addPreciseBox(car.root, cabin)`, once; at each place of the node. By hand:
```scala
val boxes = scope(new PreciseBoxes)                                           // 24 MB, four at once
val sun = scope(new SunMaps(scene, SunShadows(), boxes))
val maps = scope(new LampMaps(scene, placer, LampShadows(), boxes))           // the same ones; either may be without
…
boxes.ask(car, cabin)                                                         // in each list before any `plan`: a box in the space of a node, or of a Placement
```
- **A pixel inside a named box**, found by its place, reads the maps of the box instead of the common ones: one of the sun, and one for each lamp that shines into it; over the last 5 cm the two are mixed. Outside nothing changes.
  The row of a lamp names its map in the first box, that the one in the next, so a lamp that shines into no box pays one comparison. A list of the lamps of each box would make every pixel look for its box first.
- **The shader of a pixel stands at the edge of the registers there are**: one number more that lives through the taps is up to 8 % of a picture by night on the 4080 (the side of an image, which was a constant). So `lampLight` multiplies
  lux by what the surface sends before it asks for the shadow. In the other order, equal but for the last bit, that is lost.
- **The shader reads two maps of a lamp at most**, as without boxes: a box only chooses which. A third call of the filter in the text, or a loop around one, made all pixels of a street 9 to 27 % slower, though none was in a box.
- **A map covers the sphere around the box**, so its size does not breathe as the body turns; its texels are tied to the body, so its own shadows on itself stand still: they turn with it, and when the light turns as little as
  they can, without a jump at any direction. What stands between the box and the light is drawn too.
- **The size**: a texel is a pixel at the nearest place of the box, not finer than `finestTexel`, 1.5 mm; side at most `side`, 2048, for the sun and `lampSide`, 1024, for a lamp, each up to 4096. A cabin from its seat (a sphere of 1.6 m): 2048 is 1.6 mm, 8 MB,
  no difference seen from 256 directions of the sun; 1024 softens a rim on the knees. A street lamp: 1024 is 3 mm, 2 MB; at 512 the light leaks past the rim. A second car 20 m away takes 512, 0.5 MB.
- **The sun and four lamps are 16 MB**. Four layers of 4096² in D32F, 256 MB, were tried: 32 bits are not needed. A map of 4096² is an image of its own, 32 MB, in the room of four empty pages: the sun of 2048 and two such lamps want `megabytes = 72`.
  A card without memory for one is not asked again until another change of `precise`: the map has 2048 then.
- **A map of a box is drawn anew** when the box or a thing in it or on the way to the light moves, or the light by half a texel: in a car that drives, all of them every frame; in one that stands, when a wheel or a hand moves,
  and otherwise never. What stands in a car has no map of its own: the light turns around a car that drives, so it would be good for no frame but its own.
- **Which lamps**: the four brightest in the box, `PreciseShadows.lamps`, by their candela towards it now, `factor` and a hidden node counted: the most of its middle and of its side nearest to the axis of the beam. A `LampMaps` made by hand
  has them of a `LampCandela`; without one it takes the reach for them, where a lamp gives 1 lx if a program says nothing else, and a headlamp aimed past the box is chosen before the street lamp that lights it. One that has a map
  keeps it until another is brighter by a quarter. A lamp under a twentieth of the brightest one or of the sun keeps its common map: nobody sees it change, and by day no lamp has a map here. So does a lamp within the
  sphere or right at it, a dome light: its own faces of 1024² are 2 mm at a metre. The map is one face, whatever the lamp is, aimed at the sphere.
- **`sun.plan` goes before `maps.plan`**, the other order is refused: the sun has room first, then lamps, the brightest first. 24 MB are a sun of 2048² and eight lamps of 1024².
- **Several boxes**: by `priority`, then by size on the screen; four at most, a pixel in two takes the first; at the edge of that one a lamp is mixed with its common map, not with the second box. What does not fit gets a half of the side, then the common maps, and `report` says so (`PreciseBoxes.smaller`, `withoutMap`).
  A map changes its side when it is too coarse, or finer than needed by 2.5 times and not 2, so it does not go to and fro.
- **One viewpoint has one set**, for all its displays and mirrors. What nobody names costs nothing: no memory, and no time that could be measured. The first page stays when a box is named no more.

## 6. When a budget is short
What a program sees of it is in `README.md`, 5: the engine keeps to the numbers of the program and tells what came of it (decisions 25, 25a). `app.shadows.lamps.report` is the same each frame.
- **Bytes of lamp maps**: all sides are halved, the largest first, until the sum fits; 64² is kept for everyone, 8 MB for 1000 cones. If even that is too much, the farthest have none.
- **Texels a frame**: first maps never drawn, then those that count most, size by how late they are. The others keep the old map, and a lamp that moves throws the shadow of where it was. A frame has 256 faces, so after a jump a town takes 4.
- **Memory of the card**: lamps have as many pages as could be made; the maps of the sun are made all at once or not at all, and without them it casts no shadow. A page is asked for again each second, the sun after one, three and more: images that another setting gave up keep their
  memory for some frames. `refused` of a `LampMaps` tells.
- A list that is given up is noticed: what it was to draw is asked for again.
- **Each kind of shortage is said once**, when it first comes, and again after a change of its settings. `tell` of `Lighting` takes the line, that of an app is `ProstorApp(tell = …)`.

## 7. Settings, and a place in the air
- `LightSettings` is one field, `light`, of `AppSettings`, and lives as the rest of them (decision 27); by hand it is `maps.settings = …`. A change of `sun` makes its images anew and draws all levels in one frame; of `lamps` and `precise` images, and
  the maps are drawn within some frames; a filter, a bias, `band` and `lampPixels` change nothing on the card.
- A box for a cabin that drives by night with `lampSide = 4096` is 0.26 ms more for its lamps, with `megabytes = 128` and `finestTexel = 0.0007`.

**A place in the air**, of smoke or haze, has neither a triangle nor a reflector. `sunShare` and `litShare` take a triangle or a slope of 0: such a place shades nothing by itself and needs no bias. `airLight` gives the light there for a cube
of air: `airLampCount(light, place)`, for each `airLamp(light, place, i, cell, towards, metres)`, the lux with its shadow, and `airSunShare(light, place, towards, cell)`. Shadows are the mean of 8 places of the cube, four texels each. It works in a compute pass, behind the eye and outside the view too. None of these pieces knows a scene.

**Within three cells of a lamp**, `luxNearLamp`, the light at the middle of a cube is not that of the cube: a headlamp lit one cell of 1 m alone, a square on the picture, and by where in its cell it stood gave the air around it 0.55 to 3.1 of its light, mostly too little. There the beam is cut into 16 parts, 4×4 of
a window or rings of a cone, and each gives a soft ball of 1.4 cells its integral along the way through it. Cells around a lamp have 0.83 to 0.97 of the light, whatever the place and the turn. Four shadows, one for four parts: one for each took a half of the added time.
A ball reaches behind the lamp by its radius, so with cells of 1 m the air there glows to some 1 m. `Beam.around` has no parts, for it may be bright where none looks: it is lit by the middle of a cell as ever.
Balls of 1.1 cells, the least whose sum over cells does not depend on the place, still showed the corners of cells; those of 1.7 only blur more.

**What is read for a pixel** is told by `light_read`: `sunMapsAt` and `lampsAt`, for the views of a scene (`SceneView.SunMaps`, `SceneView.Lamps`); another `SceneLighting` gives both in its `viewGlsl` or has no such views.

**What has a map** is told by `sunFrusta`, `lampFrusta` and `boxFrusta` of `LightMaps`, made when asked for from what the maps themselves keep: that of a lamp from its `LampMap`, so a map that is late stands where it was drawn from. A level
of the sun is told by what the shader reads of it around the eye, `reach`, not by its whole map: its square on the ground, `at(height)`, is where `SceneView.SunMaps` changes its colour. A lamp or a box without a map is there with a side of 0.

## 8. Glass and mirrors
- **Glass casts no shadow and lets all light through** (not chosen by pictures yet). A pane takes 10 to 25 % of the light: seen only beside the same thing without glass, and a cabin's materials can be darker by that much.
  Blended things and markings cast none; cut-outs cast by their alpha. It agrees with rays, which go through glass (decision 19). If tinted glass is wanted: a second image of colour beside the map
  of a box, 4 bytes a texel, 16 MB for 2048².
- **A flat mirror is one more view** of the same `seen`: LODs, sun, grid, lamp maps, boxes and far lamps are those of the viewpoint, for all of them are asked by place and none by screen. Far lamps are drawn
  into its picture by its own pixels, those behind its plane left out: `scene.mirrors.draw(list, seen, picture, light)(draws => farLamps.draw(list, draws, light))`. It takes `CullView`s of kind `Mirror` and its plane as the near one.
  `MirrorLightSuite`: against a drawing from behind the glass it errs by 0.02 % of the light with 24 lamps and a pane, by 0.006 % with the shadows of the sun.

## 9. Bytes and time
Measured 2026-12-23 by a prototype outside the modules, but far lamps, the grid and the filter by the module, D16, the Deck idle, its clock not held. **Estimates are marked ~.**

| Memory, MB | by default | with `sun.side = 1024` |
|---|---|---|
| sun: 7 levels, 4 shown, the spare | 96 | 24 |
| lamps: 27 to 57 for 1000 with 40 headlamps, 72 in pages with holes | up to 128 | up to 128 |
| boxes: a cabin 16, a second car ~1 | 24 | 24 |
| lists of draws, grids, lamps | ~7 | ~7 |
| **all**, of 256 | **up to 255** | **up to 183** |

| ms, a night street of 1000 lamps | Deck, 1280×800 | 4080, 2560×1440 |
|---|---|---|
| light of lamps, diffuse and highlights, 30 m | 0.6 to 0.9 | 0.05 to 0.08 |
| their shadows, tent 7×7 (5×5) | 1.4 to 2.2 (1.0 to 1.6) | 0.07 to 0.12 (0.06 to 0.10) |
| the shadow of the moon, or of the sun | 0.55 to 0.7 (0.41) | 0.06 to 0.08 |
| maps of lamps on a drive: of solid things; many leaves are three times as dear | 0.45 | 0.13 |
| culling for them, 32 maps, in that | 0.34 | 0.023 |
| a box: the sun 2048² and four lamps of 1024² | 1.3 | 0.1 |
| far lamps, with a sky | 0.025 | 0.005 |
| **all** | **~4.5 to 6** | **~0.5** |

- **The maps of the sun, by the module on the street of the examples with one car**, ms on the Deck (the 4080), mean and worst of 540 frames; they come on top of the table:

  | | mean | worst |
  |---|---|---|
  | nothing moves | 0.000 (0.000) | 0.000 (0.001) |
  | a walk beside the car | 0.08 | 0.76 |
  | behind the car | 0.15 (0.06) | 0.36 (0.37) |
  | the same towards a sun 18° high | 0.18 | 1.06 |
  | all levels in one frame, the first one | | 10.3 |
  | that car with all levels drawn in each frame | 7.3 | 8.1 |
  | 40 cars from the start to 50 m/s, from the seat of one | 0.94 (0.19) | 1.5 (0.99) |
  | the same towards a sun 18° high | 1.07 | 2.2 |
  | 40 cars at 50 m/s scattered over 700×1100 m | 0.50 (0.13) | 1.46 (0.19) |

  Of 40 cars, 2040 parts, the CPU takes 1.2 ms of its 3.4 for the maps on the Deck, 0.5 on the PC. Three displays of 2560×1440 read the same maps: 0.13 ms for the reading on the 4080, 0.24 for the maps.
- **A precise box of the sun**, a cabin from its seat, 2048², drawn in each frame: 0.30 ms on the Deck (0.37 among 40 cars), 0.02 on the 4080. Reading it in place of the first level: nothing on the Deck, 0.02 on the 4080;
  0.1 ms of the CPU. Without a box the picture takes what it did before there were any (0.42 ms on the 4080).
- **A precise box by night**, a cabin that drives among street lamps, four maps of 1024² drawn in each frame: on the 4080 at 2560×1600 0.03 ms for the maps and 0.04 for reading them, 0.14 of the CPU; on the Deck at 1280×800 0.63, 0.35 and 0.8.
  Without a box, on the 4080: nothing that could be measured.
- Three displays of 2560×1440 on the 4080: 0.3 to 0.6 ms for light and shadows of the lamps, section 4, where few shine on a pixel.
- **What an app has by default**, scenes of the bench without it and with it, ms of the GPU:

  | | 4080 | Deck |
  |---|---|---|
  | `drive`, the sun, the box of the cabin, by day | 0.30, 0.44 | 2.7, 3.9 |
  | `cabin`, the same from the seat | 0.32, 0.53 | 3.5, 6.4 |
  | `street`, the sun | 0.60, 0.99 | 7.8, 9.8 |
  | `cabin-three`, dusk, 7680×1440, a hundred lanterns each 30 m that reach 22 m, all round | 2.8, 6.5 | |

  Of 6.2 ms of the last one, a place of the street with 94 % of the pixels solid and 80 % behind glass: 2.6 are without lamps, 2.05 the same on solid things, 1.2 on glass, 0.4 in mirrors. A solid pixel reads 4.9 lamps, 2.7 of them shine on it and 2.1
  get through their maps; one through a windscreen 6, 2 and 1. A lamp that shines on a solid pixel is 0.75 ms of it all, 0.45 of them its map. Which bits of the shader a driver keeps in registers moves these by 0.3 ms: measure a whole frame.
- **What a setting saves in a cabin** at 2560×1600 on the 4080 (2026-12-24), by night of 1.63 ms: lamps that cast no shadow 0.44, `Tent5` for lamps 0.04; by day of 1.19: `band` 0.5 takes 0.02 more, three levels by 5 take 0.01 less.
- **A lamp away from the glint of a glass asks no map**: what a surface sends of it is worked out first, and less than 1e-5 cd/m² of a lux ends it. `cabin-three` at seven places of the street 5.9 → 5.3 ms, by 0.3 at least, and by 0.1 of 255 at most.
  In vain there: no maps for light under 1/128 of what the pixel has, four taps at the corners of the tent first, the filter known to the compiler.
- **The parts of a road by day and by night** on three displays, and what of the shadow of a weak moon was tried: `scene/DESIGN.md`, 9.
- **What the sun costs and what makes it cheaper**, 40 cars from the seat of one with a precise box, ms of the GPU, mean; the defaults are for three displays of the 4080, the Deck is no bound (decision 25c):

  | | 4080, 7680×1440: maps, reading them | Deck, 1280×800 |
  |---|---|---|
  | by default | 0.24, 0.15 | 1.28, 0.39 |
  | the box of 1024² | 0.23, 0.15 | 1.04, 0.40 |
  | that, levels of 1024², tent 5×5 | 0.15, 0.12 | 0.57, 0.29 |
  | `sun` null | 0, 0 | 0, 0 |

- **On the Deck a night street takes more than 16 ms when the clock is low**: without lamps 7.6 ms at 1600 MHz, some 10.8 at 1040, and 4.5 to 6 for lamps. The first things to give up: tent 5×5 (0.9 ms), a box (1.3), texels a frame.
- **A program without any of this pays for its opening alone**: `street` by day with `sun`, `lamps` and `precise` null takes 0.610 ms on the 4080 in place of 0.600, colour 0.288 in place of 0.280; on three displays
  the change is under what could be seen. Two sets of pipelines, with this light and without, would save it and are not worth a scene that changes its shaders when the first lamp comes.
- **Bandwidth**: a map of 2048² is 8 MB. On the Deck 0.47 ms to fill one with solid things, 1.55 with a shader that cuts leaves out, 1.04 to copy one: so solid things have a pipeline without a fragment
  shader, and only rectangles are copied. A clear of a whole image is free, of a rectangle it is not. 6 million texels are 12 MB a frame; 7 whole levels would be 56.
- A lamp with a tent 7×7 over the whole screen is 0.39 ms on the Deck: **a pixel should be in the light of few lamps**. Beams that end where they do in life, 75° for a street lamp, matter more than any filter.

## 10. Rejected
- A fade from the old map of a level to the new one, against the jumps of a sun that turns: with short steps nothing is left to hide. By itself it shows two edges 10 to 95 m apart; a second map for each level and what moves in it are up to 88 MB, and each pixel reads twice. Not built.
- The same mended in the shader, by the depth of what casts: the shader of a surface has no register to spare, section 1. Not built.
- D32F: twice the memory, no difference in time (0.470 and 0.469 ms for 2048²).
- The penumbra for lamps, by the size of their lenses: `lamps-cabin` 1.53 → 2.27 ms, `street-shadows` 0.97 → 1.39 on the 4080, for each lamp of a pixel pays it, and their lenses are small and near.
- Kernels of all texels read by gathers: 6×6 0.94 ms, 8×8 1.48 against 0.48 of a tent 7×7 as wide.
- The culler of the displays for shadows: 32 lists of 100 000 objects are 200 MB, and ~0.1 ms a view against 0.004.
- Slots for the nearest lamps with a fade: 1000 small maps take less than 16 large ones.
- A cascade fitted to the frustum: it moves with the head, differs by display and must be drawn whole every frame.
- Levels drawn whole each frame: 7 × 0.5 ms and their triangles on the Deck. Copied whole: 1.04 ms each.
- Moving things in a map of their own, read beside the still one: every shadow twice, 2.7 ms more.
- A grid of the screen: another for each display, none for mirrors and rays (decision 21).
- Levels of cells by distance: from 2 km up to four times dearer on the RTX 4080 and thirteen on the Steam Deck, and 58 ms to put 300 lamps of 200 m anew, section 4.
- Two cubes cut by the number of lamps, of 128 m and of all: 20 to 60 % dearer than levels from the street, though 9 µs faster than the grid of now from 2 km.
- Nine pixels for a far lamp; one pixel: section 4.
- A dithered shadow of glass: noise.
- A second tile of a lamp's map for what moves: section 4.
- Three maps of one lamp for a pixel: section 5.
