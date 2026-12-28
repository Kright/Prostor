# prostor-smoke: how it is made

For who changes the module; how to use it is in `README.md`.

Stands on `prostor-view`. Lamps and the shadows of things are functions a program gives it: those of `prostor-light`, or its own.

## 1. The calls, and why they are so
- **`amount` is mass times 4 to 8 m²/g**, so a program that knows grams may use them, and it stays what it is as the smoke spreads.
- A source goes evenly to where it is told, so there are no beads at 200 km/h. A game calls `emit`, `move` and `advance` in the rhythm of its physics or of its frames.
- **`drawLit` comes once in a list after each `scene.select`**, as soon as `FrameLamps` is written and before mirrors and the prepass: maps of shadows are drawn later than the sky is asked. A list that forgot it is told by the next one.
- Without `lamps` the passes are recorded where the scene asks for the data of its environment, in `scene.select`.

## 2. What smoke is and how it moves
- **Puffs: soft balls in space**, density `(1 − r²/R²)²`. The depth along a ray and along any part of it is a polynomial: no steps, no `erf`, no plane that faces a display.
- **On the CPU, plain numbers.** A source takes a step 30 times a second, half of them at once and half between; from a step to the next all of a puff changes evenly, so it is known at any moment. A puff goes over to the velocity of the air around it in `0.1 + 0.22 R` seconds. The air is: the wind; ten waves of parabolas without divergence, 1 to 16 m long; the flow around three balls for each body;
  what bodies left behind them, a drag and two rolls; heat. It turns by the curl of the waves, grows by `0.4 / R` m/s and by its speed through the air, lies on the ground and is pushed out of bodies.
- **Puffs that overlap become one**: when the neighbours of a puff on its trail cover its place, it gives them its amount over half a second and more. No pop, and few puffs: 60 are born a second at a wheel, 330 to 370 live after 20 s of drift, 170 after
  20 s on one spot. Over a half of `mostPuffs` they give themselves sooner; when it is full, the next one born has what did not fit.
- **1500 puffs of two cars take 0.28 ms a frame on the desktop, 0.63 on the Deck**, one thread, no allocation: `smokeMotionBenchmark` of the tests. A step of all of them for each frame took 0.95 and 2.0.

## 3. How it is drawn
Four passes of compute, then one function in every shader that asks for the air.

1. **Density**, a grid of the world: 4 levels of 64×16×64 cells around the viewpoint, 0.35, 1.05, 3.15 and 9.45 m, 280 m to each side, two more, 28 and 85 m, for `farthest` over 280, moved by four cells at a time. A puff is widened by 1.2 to 1.6 cells, so a level holds its amount however
   fine it is. **In height they lie where the smoke is that the eye sees**, by its mean and twice its spread, and not around an eye above it: a level is 16 cells high, so from 10 m above smoke on the ground was in cells of 1 m,
   from 25 in those of 3 m, whose squares were the edge of a beam. From above they reach lower by up to ten cells, as far as the ground: over high smoke the finest were at its top, and lamps stand below. **The finest level is not made where a texel of `ways` is 1.4 of its cells**, 14 m over the smoke with 8.5 mrad, 36 with 3.4, and gives way from 1.2 on:
   it is most of the price from above, two thirds of the light, and adds little there. Without it the edge of a beam is off by 0.03 rms from any height, with it by 0.01 to 0.02; without the second, by 0.1, so that one stays.
2. **Light** of a cell, section 4.
3. **Ways**: that light by direction and distance, 8 slices, so a column needs one fetch a slice, not 4 to 12. Of a slice, 3 m thick 25 m away, only what is in the box around all puffs and over the ground:
   over smoke cells are not lit, under the ground they are coarser. Both together, the share of a beam in a layer from 10, 25 and 50 m above: off by 0.01, 0.01 and 0.04 rms, with 8.5 mrad by 0.01, 0.04 and 0.06, before by 0.03, 0.12 and 0.48.
4. **Columns**: a map by angle around the eye, `SlicedEyeField` of `prostor-view`, common to all displays. A texel is **an angle**, not a number of pixels. A group of 8×8 finds its puffs by a mask; they come sorted
   by their near side. A texel lays each over 32 or 48 slices, logarithmic up to 280 m, and as many more of the same steps as `farthest` asks, 63 for 1500 m, **lights a slice when no later puff can reach it, and stops when 0.4 % is left to see**. Only 16 slices are in shared memory at a time.
   Results: `whole`, all the way; `volume`, by slice, at a half of the resolution, the slices as tiles of one image. Behind smoke the light that is left is exact to 0.006 whatever the slices are; inside a puff that is 2 deep a metre it is
   wrong by up to 0.21 with 32 slices, 0.12 with 48.

**A way that begins elsewhere**, at the glass of a mirror or where a ray was turned, is not on the map: `throughAir` and `skyRadiance` march it through the cells, 24 steps that grow with them, inside the box around all puffs, and where it misses the
box that is all they cost. So smoke in a mirror is as fine as the cells and has no billows. A ball is off by 0.03 of what it lets through; a trail in a flat mirror by 3 % of a camera behind the glass. The cells are lit
for the eye of the viewpoint: lamps in smoke are right in its own mirrors, not for a ray far from it.

A fragment of the display reads `volume` at its own distance and adds what the finer `whole` knows more, by the share of the smoke before it. What this gives without a line of code more:

| | |
|---|---|
| edges with MSAA | a fragment asks for its own distance: no resolved depth, no upsampling, no halo |
| order among puffs | none inside a slice, so nothing pops: over 60 frames of a burnout the mean second difference in time stays within 0.17 to 0.23 of 255; the move of a grid adds 0.03 |
| glass, before and behind | `scene.blended` already takes the air before it off what is behind |
| fog and haze | the sky's air is under the smoke; the smoke itself is dimmed by it with `farthest` over 280 alone, by one `airShare` a slice; nearer it is nothing |
| the eye inside, several displays | nothing is special; no seam |
| far lamps | `farLamps` takes its light through `airShare`: smoke before a lamp dims it |
| a cabin | the slices of a way that are in its box are empty, to the wall; the cells to their own width |

**Far smoke**
- **A puff thinner than 2 texels is widened to them** beyond 150 to 300 m, its amount kept, and its billows fade as they get finer: a trail 3 m wide at 1.1 km changes by 15 % as the eye goes by a texel, without it by 170 %. The light it gives on the whole stays within 16 % from 100 m to 1.1 km.
- **Smoke finer than its cells is lit by its own depth**: spread over cells of 9 or 28 m a trail 7 deep lost its thickness, and with the sun behind the eye four fifths of its light by 400 m: brown beside white clouds. So for cells over 2 m the
  puffs around one are gathered to an ellipsoid, amount, middle and spread, in one loop; the depth on each way is that of the ellipsoid near by, of the cells beyond. From 100 m to 1.1 km the light stays within 6 %, the sun behind, aside or ahead. Near by, in fine cells, it is 9 % less to 33 % more. The formula against integrals over the puffs of such trails, 0.3 to 14 deep: 14 % rms.
- It fades over the last fifth of `farthest`: at 280 m too, where it ended at once.
- 100 to 200 m over the ground the cells lie around the eye, 6 of 16 below it, not 13.
- **A thin trail becomes beads by the turbulence, not by its puffs**: by the place of birth its amount varies by 9 to 14 % rms, along the line by 65 to 80 % after 3 s, whatever `radius` and `spread`; with `turbulence` 0.2 by 25 to 31 %.

**Rejected**
- Puffs born at a half or a third of their radius from each other, for a thin trail to flicker less by an eye that goes with the plane: what it lets through changes from frame to frame by 0.131 and 0.129 rms, by 0.136 at a whole one. It is `billows`: 0.18 with 0.6, 0.12 with 0.15.
- The depth on each way by the puffs themselves: as good as the ellipsoid, 0.8 ms for the light of `smoke-trail`, not 0.34.
- For each level of cells only the puffs that can reach it: 2 % of the density of a trail, which is in the coarse levels.
- One program for near and far smoke with a branch, and marches of mirrors whose loops end at a number of a buffer: other last bits near by, and 4 to 13 % more in the passes of mirrors.
- Cards that face the camera: another plane on each display, order pops, 30 layers over the screen are ~6 ms on the Deck by estimate, a half of the resolution brings depth-aware upsampling into MSAA. The cost is not bounded.
- March of a grid by each pixel of the displays, or a fluid: cells of 9 cm are 4 million, 1.1 to 4.8 ms on a strong card by the author of one; a march without noise and history has bands (decision 22).
- Froxels of a screen, one grid for density: 16-pixel cells lose the billows; engines hide it by history.
- The three places of a slice of `ways` strewn over its texel too, against the steps of a texel in the edge of a beam: 0.062 rms and not 0.063, 25 m above with 8.5 mrad.
- Cells of a level left unlit where a finer one has all of the share: 0.1 % of the light.
- A long fade of the finest level: both are made all through it.
- The levels at the top of the box around all puffs: one puff that is gone moves them by four cells, and light by a lamp jumps.
- Splatting balls was tried and given up by a studio that shipped voxels (SIGGRAPH 2026): dots, blur, broken edges, costly shadows. Here the detail is on the puffs and not in their number, a surface reads its own distance, and shadows come from the grid.
- Groups of 4×4 with all 48 slices in shared memory, light fetched by each texel: **18.5 ms on the Deck against 0.9** for nearly the same picture; some 0.5 on the 4080, which had hidden it.
- Light sampled by puff or in an atlas of tiles: a beam gets the size of a puff.

## 4. Light
- **The sun**: once scattered, `exp(−τ)` along 12 steps through the density that grow by 1.4 over cells of 0.6 of a step: the shadow of a puff is right to 0.03 in the mean; 9 steps by 1.6 over cells of 1.2 were wrong by 0.15; with the lobe of Henyey and Greenstein, `forward` 0.62: a rim glows when the sun is behind.
- **Things shade smoke** by the maps of `prostor-light`, for the sun and for each lamp. A cell asks at 8 places strewn over it, 4 texels each: asked at one by the tent of 7×7, the shadow of a post that goes by jumps from cell to cell,
  twice as much. A cell under the ground has the light of a cube that lies on it, or smoke at the ground would be dark. What smoke lets through is kept apart from it: a surface has the shadow of the car from its own map, sharp.
- **Many times scattered, why it is white**: `E / 4π · 2.2 · s^2.2 · (1 + 0.144 (1 − g) τ)^−2.44`, where `s` is the share of directions that are shut. Fitted to a Monte Carlo of a ball 0.5 to 50 deep: **23 % rms over 36 cases**;
  worst 1.7 times; the pictures of a ball by the shaders are 24 % rms from it, 1.9 times at worst: the rim of a deep one before the sun. The first guess, `1.6 s / (1 + 0.75 (1 − g) τ)`, was three times too bright in thin smoke. Albedo 0.99.
- **The sky and the ground**: 7 directions, 4 steps each, as a diffusion lets through.
- **Lamps**: a cell takes those that `airLight` finds for it, each with `candela` by the width of the cell, so a thin beam does not flicker; 5 steps towards the lamp, the same two terms. The lobe is exact, for each lamp and the eye of this
  grid: a lamp glows through smoke, and lamps on both sides are right. Against integrals of a cone, of a lamp behind smoke and beside the eye, of two: all of the light to 8 %, a way to 20. `ways` takes three places of a slice then.
- **A lamp within smoke** lights cells as a soft ball does, `prostor-light` DESIGN, section 7; by the middles of cells it was a square of 2 m, up to 0.9 off its mean picture as it went from cell to cell, now 0.09 to 0.28, 0.47 at worst from 25 m with 8.5 mrad. Behind it, from 10 to 25 m above with 3.4 mrad, 0.02 of the most there is
  0.5 m off; with 8.5 mrad, where cells are of 1 m, 0.11 from 15 m, and from 25 m 0.78, 0.34 at 1 m and 0.06 at 1.5.
- **Smoke casts its shadow** on the road, the car and itself: a share of the sun in each cell, read by the light function through `sunThrough` of an `Environment`.
- **Colour**: extinction is 0.8, 1, 1.3 for red, green and blue: thin smoke before a dark house is blue, thick smoke is white, a white house behind it is cream. The colour of a kind is mixed by its share of the density in a cell, in an image that is there only while something is not white. What is scattered many times has it twice, so deep dust is deeper in colour.
- **Only blocks of 4³ cells with smoke, or with smoke towards the sun, are lit**: 3.1 → 1.1 ms on the Deck, with fewer steps. A block whose way to the sun misses the box around all puffs asks neither them nor the sky: 0.1 to 0.2 ms less there.

**Rejected**: the mean way of all lamps kept by a cell: 2.6 times too bright across a street with lamps on both sides; an ambient term by hand; octaves of scattering, three lobes for what the fit does in one; opacity maps of the light, another for each lamp; the light near a lamp found again in `ways`, by its texels and not by cells: with 3.4 mrad a headlamp is a clean wedge and what is behind it black, but `ways` of `smoke-night` takes 0.26 ms on the 4080 and not 0.02, and from above a car 0.03 and not 0.005.

## 5. Detail
- **A noise of 64³ made on the device**, billows on billows with their slope, 1 MB. **Each puff reads it in its own turning axes**: it moves and turns with the smoke and does not slide over it.
- **Mixed without losing contrast** (after Heitz and Neyret, 2018): the mean of 30 noises is grey, so it is multiplied by `Στ / √Στ²`, and its exponent is a factor of the depth of a slice; each puff is made
  `exp(−0.44 billows²)` thinner before, and the whole is as thick as even ones: thicker by 2.6 % with `tyre`, by 3.8 with `tyreBillows`, the mean of 24 clouds.
- **Its slope shades it** against the sun and the sky, for the grid is coarser than a billow.
- `billows` falls with age by a half: cauliflower at the tyre, a veil later, as photographs have it.

Rejected: gnawing at the edge of each puff: 30 of them average it away.

## 6. Traps
- The mean and the spread of the noise, 0.584 and 0.134, are constants of its text, `smoke_noise`. Another noise without them made smoke vanish; a test reads them back.
- **A storage image is chosen by a number that is the same in all of a group.** A group of 4×4×4 that wrote four layers got one of them on the Deck, and the RTX 4080 had hidden it: so the noise has a layer to a
  group, and the grids are tiles of one image.
- **A dispatch is rounded up to groups and reaches over the edge of a tile**, into the next slice: light of the right edge of the picture came to its left one. `smoke_ways.comp` stops at the edge.
- **llvmpipe reads memory for threads that have left a loop too**, by the index they have there: the row `findLSB(0)`, −1, before the first puff killed a JVM in one start of five, where a mapping began with the buffer.
  An index has to be a good one for them as well.
- **Texels nobody wrote lie beside those that are read**: `ways` and `volume` are empty where no smoke is. A tile read on the very middle of its outer texels took the next one in by a last bit, and the edge of the map was black on llvmpipe, now and then.
- The order by near side is what lets a column stop: rows out of order lose smoke.
- What is written for an empty block is not the same as nothing: a neighbour is filtered with it.

## 7. Settings and price
`SmokeSettings` is plain data; another one between two frames is a change.

| Field | By default | |
|---|---|---|
| `texel` | 3.4 mrad | how sharp smoke is, that far away first of all. Against 1.2 mrad where anything moves, a car 12, 25 and 70 m away: off by 0.5, 0.9 and 2.4 of 255 in the mean with 3.4, by 1.9, 3.4 and 6.0 with 8.5. With 10 the smoke at a wheel 70 m away is lost |
| `firstCell` | 0.35 m | how sharp a beam and a shadow are |
| `slices` | 48 | how exact smoke is around the eye and in front of what stands in it. 32 lose what is thin before a car: the smoke at its wheels is gone from 12 m on, and all is off twice as much at 12 and 25 m. It is cheaper to make `texel` coarser. No more than 48: a puff around the eye would not fit the 16 slices that are kept |
| `mostPuffs` | 4096 | bounds the time of all passes |
| `castsShadow` | true | on the scene |
| `farthest` | 280 m | up to 1500 m: a fifth level of cells, over 850 m a sixth, more slices, programs of their own that ask `airShare` and `sunThrough` of the air. `smoke-trail` of the bench, 2069 puffs over 1.5 km, density, light, ways, columns: 4080 0.24, 0.34, 0.00, 0.12, along the trail on three displays 0.27, 0.34, 0.01, 0.30; Deck at 1478 MHz with 3.4 mrad 0.31, 1.28, 0.03, 0.92 |
| `hue` | `fine`, 0.8 and 1.3 | the extinction of red and of blue by that of green. One for all smoke and not of a kind: the way through smoke is one number, that of green, in 4 channels with its light, and the others are its powers. A hue of a kind would be a second value in every cell and slice. In the shaders it is a factor beside the usual one, 1 for `fine`, for with the number itself from a buffer some pixels are off by a last bit |
| `lamps` | true | with false it is lit as without `airLight`, no shadows of things either |

**Two sets**: the default for a card of its own, `SmokeSettings.light`, 8.5 mrad, for one like that of the Steam Deck: better than 7.2 mrad with 32 slices at the same price. The program chooses, as `drift` of the examples does.

The look is in the kind: `tyre` is soft, `billows` 1.2 and `fineness` 0.26, chosen by pictures; `tyreBillows` is cauliflower, 1.35 and 0.4, and with the eye in it takes a tenth more on the Deck, a quarter more on the 4080.

**One's own**: the pieces `smoke_noise`, `smoke_hue`, `smoke_scatter` and the shaders `smoke_light.comp`, `smoke_columns.comp` are replaced by name. What the code counts by too is in `SmokeNumbers`, which writes it into the shaders: the hue of `SmokeHue.fine`, white, the sizes of the grid and of the noise. Another way to move puffs is not open to a program.

`smokeBenchmark` of the tests, 2026-12-23, by day, ms, medians of 50 lists. The RTX 4080 was shared and its clock not held: the same scene took up to twice as long while others drew.

| | puffs | density | light | ways | columns | **all** |
|---|---|---|---|---|---|---|
| Deck 1280×800, `light`: a car after 20 s, from 25 m; at 1040 MHz | 515 | 0.18 | 0.34 | 0.02 | 0.63 | **1.2** |
| two cars, the eye in their smoke; at 1600 MHz | 1148 | 1.03 | 0.61 | 0.06 | 2.34 | **4.0** |
| the eye amid four burnouts; at 1600 MHz | 1205 | 0.87 | 0.50 | 0.02 | 1.38 | **2.8** |
| 4080, 3 × 2560×1440, 3.4 mrad, 48 slices: a car | 515 | 0.08 | 0.03 | 0.01 | 0.17 | **0.3** |
| two cars | 1148 | 0.16 | 0.05 | 0.01 | 1.29 | **1.5** |
| four burnouts | 1205 | 0.19 | 0.05 | 0.01 | 1.07 | **1.3** |

With lamps, `tools/bench times smoke-night`: a street from the seat of a car, 1280×800, 3.4 mrad, lanterns and 8 lamps of two cars, all with shadows, density, light, ways, columns: 4080 0.06, 0.08, 0.01, 0.18; Deck at 1600 MHz 0.14, 0.59,
0.23, 0.92. The shadows of the sun on smoke are not timed yet.

**From above**, by night in the light of two headlamps, Deck at 1600 MHz, 8.5 mrad, all four passes, against levels that lie around the eye: a car after 20 s from 2 m over the ground 1.53, not 1.63, from 10 m 2.19, not 1.97, from 15 m 1.93, not 1.33,
from 20 m 0.96, not 1.02, from 25 m 0.92, not 0.91, from 50 m 0.89, not 0.79. So it is dearest, by a half, just before the finest level goes, and never dearer than from 10 m. A wide layer from 25 m, `smoke-above-light`: 1.42, not 1.50;
with 3.4 mrad, `smoke-above`, the finest level is still there: 4.61, not 3.23, and on the 4080 0.45.
The soft balls of lamps near by are in the light of cells, on the 4080 0.01 to 0.03 ms more, on the Deck 0.03 to 0.05: `smoke-night` 0.48 to 0.53.

**In mirrors**, the pass `mirrors` before the march and with it, 4080: `smoke` 0.08 and 0.19, `smoke-three` 0.09 and 0.14, `smoke-night` 0.21 and 0.30. `smoke-mirrors`, three displays from the seat, every mirror full of smoke: 0.65 with it. Deck at 1600 MHz, before `airShare`, which took a fifth off on the 4080: `smoke` 0.15 and 0.33, `smoke-night` 2.46 and 3.73.

**What the scene pays**, `smokeSceneBenchmark` of `drift`, all passes that draw into the picture, ms:

| | the sky alone | a `Smoke` without a puff | amid smoke |
|---|---|---|---|
| Deck 1280×800 | 1.662 | 1.674 | 1.962 |
| 4080, 3840×1440 | 0.451 | 0.514 | 0.606 |

- **Budget**: some 2 ms at worst on three displays of the 4080, kept by day. The Deck has none (decision 25c); a game that is too slow there gives up in this order: `texel`, `lamps` in smoke,
  `mostPuffs`. The engine does it never by itself (decision 25).
- **Why it does not explode**: a texel that is shut stops; the grids have a fixed size; the puffs are counted.
- **Memory**, by the sizes of the images: 4 MB of grids, 1 of noise, 3 to 4 of columns on the Deck, some 16 on three displays. All of it is written at most once a frame.
- **No smoke**: with nothing alive, or nothing nearer than `farthest`, no pass is recorded and a fragment asks one number: 0.01 ms on the Deck, 0.06 on the 4080. The picture is the same bit for bit.

## 8. What does not look right yet
- **The inside of a thick cloud is grey, not white**: the eye gets used to an even picture and shows it as a grey card, 0.18. It is right by the rules of `EyeAdaptation`.
- **At night the eye gets used to the black around** and burns the lit smoke: the prototype held it at 1.5 cd/m². `leastNits` of `EyeAdaptation` is that number.
- **Smoke in a mirror has no billows**, only what their gaps let through on the whole: the depth of the cells is multiplied by `exp(−0.25 billows²)`, the mean over the puffs. Over six clouds of `tyre` and of `tyreBillows` a mirror
  lets through what a display does to 0.03 and gives its light to 8 %, but one way is off by 0.12 to 0.17.
- **Under a lantern a cloud is an even ball.** Its round edge is that of the light, the smoke goes on behind it. Billows are shaded by their slope to the sun and the sky alone, and old ones are faint. To shade them against "up" when there
  is no sun, as strongly as the sun does, changed nothing to be seen; it would take the direction of the light of lamps at each puff, in the pass that costs the most.
- A beam in smoke is as sharp as a cell, 0.35 m near by, and as a texel of `ways`, four of `texel`: with 8.5 mrad its edge has steps of 0.85 m from 25 m. The dark wedge under a headlight is blurred, and with 8.5 mrad from over 14 m so is the lamp, a round spot of 2 m that reaches behind it.
- **A lamp of `Beam.around` in smoke**, a lantern, still lights cells by their middles: near it light depends on where in its cell it is.
- **Far smoke in a mirror** has neither the air nor the clouds before it.
- Smoke does not feel walls and kerbs; it lies on one height of ground. A relief is a `SmokeGround` a program gives.
- Smoke that leaves a tyre does not wrap round its arch: the body is three balls and a box.

## 9. What it asks of others
| Of | What |
|---|---|
| `light` | `airLight`; far lamps drawn by the sky of the scene: each other `write` of an environment is all of the smoke once more |
| `engine` | `drawLit` between its lamps and its mirrors, when it has lamps of its own |
| `vulkan` | nothing; images in three dimensions would halve the fetches of the grids, layers are mixed by hand till then |

## 10. Tests
| Of | Suite | What holds |
|---|---|---|
| `SmokeMotion`, `SmokeSource`, `SmokeBody`, `SmokeKind`, `PuffMover`: no device | `SmokeMotionSuite`, `SmokeMotionAllocationSuite` | amounts are kept while puffs merge; none is in a body or underground; 60 and 120 frames a second and a pause end alike; no allocation a step |
| `SmokeAir` | `AirWavesSuite` | the waves have no divergence, their curl is that of their velocities |
| `SmokeNoise` | `SmokeNoiseSuite` | repeats without a seam; its mean and spread are the constants; its slope is that of its values |
| `SmokeGrid`: density | `SmokeGridSuite` | the sum over cells is the amount of the puffs to 2 %, in each level; moved by a cell, nothing changes |
| `SmokeColumns`, `SmokeEnvironment` | `SmokeColumnsSuite`, `SmokeFarSuite` | a puff against its integral in doubles, before, within and behind it; a plane pushed through a puff has no step; the order of rows of equal distance does not matter; two displays agree at the seam; nothing jumps in time; without a puff the environment is the same bit for bit |
| the light of `SmokeGrid`, `castsShadow` | `SmokeLightSuite` | a ball against the table of the Monte Carlo; a white cloud is not brighter than white ground; the shadow on the road, and none with the setting off |
| lamps | `SmokeLampsSuite`; `LitSmokeSuite` of `prostor-engine` | cones and lamps in smoke against integrals; the edge of a beam from 10 to 50 m above; a headlamp in smoke looks alike wherever it stands and is dark behind, `LampInSmokeSuite`; a wall and a roof darken what is behind them |
| ways from elsewhere, `cabin` | `SmokeAlongSuite`, `SmokeCabinSuite`; `MirroredSmokeSuite` of `prostor-engine` | a mirror shows what a camera behind the glass does and nothing from behind the glass; a cabin is empty |
| `SmokeColor` | `SmokeColorSuite` | blue that grains take is missing from the cloud, more from a deep one |
| `Smoke`, `SmokeSettings`, `SmokePanel` | `SmokeAppSuite` of `prostor-engine`; `DriftSuite` | each setting changes the picture, and is taken back without a trace |
