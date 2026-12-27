# Meshlets

A mesh cut at import into pieces of some hundred triangles, each with its bounds, and culled one by one: **an option, off by default**, for a model has to be cut first.
It is built by steps, each measured before the next. Decisions 12, 14 and 17 hold: versions are chosen once for a viewpoint and by whole objects, so a piece is only drawn or left out.

## The rules
- **Off it costs nothing**: no pass, no buffer, no byte in a prepared file, and the picture and the numbers of a frame are those of before.
- **On, the picture is the same to the last bit** as of the same cut model drawn whole. A piece is left out only when nothing of it can be seen: outside of the display, turned away whole, or behind what is drawn.
- **A mesh that is not cut is drawn as ever**, beside those that are, in the same scene.
- **Nothing overflows silently**: an object whose pieces find no room in the lists is drawn whole.
- The order of what is drawn is fixed, as in `scene/DESIGN.md`, 4: two runs are equal bit for bit.

## The switches
**One, said when the program starts**: `hasMeshlets` of `ProstorApp`, or of a `Scene` without an app. What loads for the scene, `ModelLoader`, `WorldStreamer` and `LeveledModel`, asks the scene.

| Where | What | Default |
|---|---|---|
| `ImportSettings(meshlets = …)` of `ModelImport.prepare` and of `ModelCache` | the import cuts, and the prepared file is another one than that without | `false` |
| `ProstorApp(hasMeshlets = …)`, as `hasRays` | `app.load` and `app.build` ask the import to cut; the scene has room for pieces | `false` |
| `Scene.cullsMeshlets`, `AppSettings.cullsMeshlets` | whether pieces are looked at, for an app made with them; changes between two frames | `true` for such an app |

## The data
`Mesh.meshlets`, null for a mesh that is not cut: `Meshlets`, a `MeshletStream` of 32 bytes a piece and where the pieces of each version begin. **A piece is a range of the indices of its version**: the import puts the triangles in
the order of the pieces, so the same mesh is drawn whole by the same indices as ever. Bounds are a ball and a cone of the normals, as meshoptimizer makes them. The cone is without its apex: a piece faces away whole if
`dot(center − eye, axis) ≥ cutoff × |center − eye| + radius`. That is so on paper: a grid of pixels may turn over a triangle that is narrow and nearly edge-on, and then it is drawn. So the scene wants an angle more, by the last four bytes: `narrowest`,
the least height of a triangle of the piece, which `MeshletStream.measureNarrowest` finds and the import writes. 0 is a piece that nobody has measured, or with a triangle without area, and it loses the test by the cone.

| What | Why it is drawn whole or loses the test |
|---|---|
| meshes with bones, live meshes, materials that move vertices | the bounds would be wrong |
| two-sided materials | no test by the cone; the others hold |
| blended things, markings | drawn whole: their order is that of objects |
| a mesh of few pieces | an object is tested already: a bound to be measured |

## The steps
1. **What a frame waits for**: scenes of dense models in `bench`, and what share of their triangles could be left out at best.
2. **Pieces as ranges of the index buffer**, found by the compute passes there are and drawn by `drawIndexedIndirectCount`. For every card.
3. **Mesh shaders**, `VK_EXT_mesh_shader`, optional, if step 2 leaves something to win.

Versions chosen a piece at a time are not planned: it needs a filter in time to hide its switches, which the engine has not, and makes triangles of a pixel, the worst for forward shading; rays would have to follow every cut.

## Measured
### What a frame waits for (step 1, 2026-12-25)
1280×800, one display, 4 samples. A laptop with a **GTX 1650**, NVIDIA 595.99.02, whose clock wanders: 1455 to 1710 MHz here. The **Steam Deck**, RADV of Mesa 26.2.0-devel, at 1600 MHz. The RTX 4080 has a section of its own below. ms of the GPU, by
`tools/bench times --alone`, scenes in `StreetScenes.scala` and `DenseScenes.scala`:

| | versions | objects | triangles | GTX 1650: frame | depth | colour | Steam Deck: frame | depth | colour |
|---|---|---|---|---|---|---|---|---|---|
| `street` | by distance | 2267 | 1.12 M | 6.24 | 2.73 | 2.55 | 8.37 | 3.36 | 3.95 |
| `street-finest` | the finest, fixed | 2194 | 9.21 M | 18.4 | 7.07 | 7.65 | 16.1 | 5.61 | 7.97 |
| `dense-pillar`, one mesh a step away | by distance, which gives the finest | 3 | 1.03 M | 3.08 | 0.71 | 2.05 | 4.75 | 0.83 | 3.46 |
| `dense-knots`, twelve | by distance | 14 | 0.22 M | 1.42 | 0.29 | 0.82 | 2.98 | 0.52 | 2.04 |
| `dense-knots-finest` | the finest, fixed | 14 | 3.84 M | 5.23 | 1.38 | 3.51 | 7.85 | 1.74 | 5.66 |
| `dense-ground`, one mesh around the eye | one, the finest | 1 | 2.00 M | 2.45 | 0.55 | 1.60 | 4.16 | 1.03 | 2.75 |
| `dense-rocks`, a scan around the eye | by distance, which gives the finest | 1 | 1.26 M | 3.28 | 0.78 | 2.18 | 5.06 | 1.01 | 3.60 |

`versions` to `commands` with the pyramid take 0.1 to 0.2 ms. Maps of the sun are drawn anew in the street alone, for its cars.

**Triangles or pixels.** The same versions in a picture of 80×50, where hardly a pixel is left, take of the whole frame: `dense-pillar` 39 % on the GTX 1650 and 17 % on the Deck, `dense-ground` 48 and 33, `dense-knots-finest` 61 and 34, `street`
38 and 34, `dense-rocks` 49 and not measured. So **the Deck waits for pixels**, small triangles among them, in all of these; the GTX 1650 waits for triangles in `dense-knots-finest`, and about evenly for both in `dense-ground` and `dense-rocks`.
`street-finest` was not made small; its 8 million triangles over `street` cost 12 and 8 ms.

**What could be left out**, percent of the triangles the engine draws today, so after whole objects outside or behind others are gone. By the CPU for the eye of the scene, pieces of `meshopt_buildMeshlets` of at most 64 vertices and 124 triangles, weight of the
cone 0.25. *Hidden*: the ball of a piece against the farthest depth in 4×4 texels, as for an object; the depth is of opaque things alone, one sample a pixel, so an estimate:

| | outside | turned away | either | **or hidden** | at most 64 triangles | 32 | of two sides |
|---|---|---|---|---|---|---|---|
| `street` | 7 | 3 | 8 | **29** | 30 | 33 | 78 |
| `street-finest` | 1 | 1 | 2 | **69** | 71 | 74 | 87 |
| `dense-pillar` | 44 | 49 | 78 | **79** | 80 | 81 | 0 |
| `dense-knots` | 12 | 8 | 19 | **25** | 31 | 45 | 0 |
| `dense-knots-finest` | 12 | 31 | 39 | **73** | 75 | 78 | 0 |
| `dense-ground` | 77 | 8 | 79 | **88** | 89 | 90 | 0 |
| `dense-rocks` | 69 | 0 | 69 | **73** | 74 | 76 | 100 |

**What that is worth**, ms of a frame, GTX 1650 / Steam Deck: the same picture of meshes from which these triangles are gone beforehand, one kind after another, so the culling itself is free. The last column is no bound: each piece is an object
of its own, culled by the passes there are, without a cone, and their price is in it.

| | whole | without those outside | and turned away | **and hidden** | the best gain | pieces as objects |
|---|---|---|---|---|---|---|
| `street` | 4.05 / 8.00 | 4.03 / 7.97 | 4.01 / 7.96 | **4.18 / 7.69** | none / 4 % | |
| `street-finest` | 13.9 / 15.1 | 14.2 / 15.0 | 15.3 / 15.0 | **6.84 / 10.1** | 51 / 33 % | |
| `dense-pillar` | 2.89 / 4.71 | 2.50 / 4.60 | 2.15 / 4.58 | **2.15 / 4.58** | 26 / 3 % | 2.09 / 4.69 |
| `dense-knots` | 1.42 / 3.07 | 1.42 / 3.09 | 1.42 / 3.11 | **1.41 / 3.08** | 1 / 0 % | |
| `dense-knots-finest` | 7.71 / 8.42 | 7.26 / 8.11 | 6.25 / 7.86 | **3.98 / 6.26** | 48 / 26 % | 3.66 / 6.57 |
| `dense-ground` | 2.39 / 4.33 | 1.67 / 3.58 | 1.65 / 3.57 | **1.51 / 3.33** | 37 / 23 % | 1.58 / 3.59 |
| `dense-rocks` | 3.21 / 4.97 | 2.27 / 4.65 | 2.29 / 4.64 | **2.22 / 4.56** | 31 / 8 % | 1.99 / 4.74 |

Compare along a row, not with the first table: here each object has vertices and a command of its own, which on the GTX 1650 makes the knots dearer and the street cheaper, nobody has looked why, and the cars stand still. On that card steps under a tenth are
noise (15.3 after 14.2).

What follows:
- **With versions by the distance pieces win nothing in `street` and `dense-knots`**, 4 % at best on the Deck, before their price. Versions have done the work: 18.4 → 6.2 ms and 16.1 → 8.4 in the street. The large gains are where they are fixed.
- **They can win where one mesh lies around the eye** or stands before it and stays fine: 0.7 to 1.0 ms on the GTX 1650, 0.1 to 1.0 on the Deck. At least half of it, and nearly all in the ground and the scan, is what is outside of the display, and that needs no
  meshlets: cut into objects such a mesh gets as much from the engine as it is, by the last column. `HeightMap.tiles` makes larger ones; how large they may be was not measured.
- **The cone** is worth 0.35 and 1.0 ms on the GTX 1650 in the pillar and the finest knots, 0.25 at most on the Deck, and nothing for models of two sides, as the scan is and most of the street. Pieces smaller than 124 triangles leave out little more, but for `dense-knots`.
- Not looked at: maps of shadows, one of which takes 3.5 to 8.3 ms in the frames that draw it in `street-finest` and 0.7 to 1.2 in `street`; displays wider than one; how pieces of cut-outs, 40 triangles on the average, would do with a command each.

### Pieces culled in compute (step 2, 2026-12-25)
`MeshletsBenchmark`: ms of a frame of the GPU, culling + depth + colour = all, pieces off → on by turns, 1280×800, 4 samples, no lamps, bumpy rocks cut by the import, some 94 triangles a piece.

GTX 1650, 2026-12-25:

| What | without `skipsCovered` | with it | triangles of the colour, with it |
|---|---|---|---|
| one rock of 2 million triangles, near the eye | 2.51 → **0.98** | 2.75 → **1.19** | 1.96 M → 0.14 M |
| 900 rocks of 20 000, the finest versions | 8.73 → 8.27 | 1.45 → **1.13** | 1.41 M → 0.19 M |
| 10 000 such rocks, versions by their errors | 1.36 → 1.41 | 0.64 → **0.74** | 0.22 M → 0.12 M |
| 20 walls of 100 000, all in view: the price | 3.67 → 3.78 | 3.91 → 4.02 | 2.01 M, the same |

Steam Deck, RADV VANGOGH of Mesa 26.2.0-devel, 2026-12-25, idle before, the mean of two runs, which differ by less than 0.5 %, the walls by 2 %. Again: `DECK="ssh user@host" tools/deck run scene me.kright.prostor.scene.MeshletsBenchmark AMD near many price`, 3 minutes.

| What | without `skipsCovered` | with it | culling, with it | depth | colour |
|---|---|---|---|---|---|
| one rock of 2 million triangles, near the eye | 4.00 → **3.05** | 4.37 → **3.45** | 0.13 → 0.29 | 1.24 → 0.83 | 3.00 → 2.34 |
| 900 rocks of 20 000, the finest versions | 13.12 → 12.71 | 2.86 → **2.45** | 0.16 → 0.31 | 1.02 → 1.04 | 1.68 → 1.10 |
| 10 000 such rocks, versions by their errors | 4.12 → 4.21 | 2.19 → **2.35** | 0.19 → 0.42 | 0.77 → 0.78 | 1.23 → 1.16 |
| 20 walls of 100 000, all in view: the price | 6.74 → 6.78 | 7.08 → 7.21 | 0.14 → 0.23 | 1.68 → 1.69 | 5.26 → 5.30 |

- **It pays where a thing is dense for its place on the picture**, and by more than half when it is near. Where versions have done that already it loses 0.1 ms, 15 % of so cheap a frame: half of the triangles go, and they were 0.02 ms.
- **On the Deck it pays at the same places and less**: 21 % near the rock against 57 % on the GTX 1650, 14 % of 900 rocks against 22. It waits for pixels: 14 times fewer triangles take 0.66 of 3.00 ms from the colour. The price is 0.1 to 0.2 ms.
- **`leastMeshlets` of 16 holds on the Deck**, with `skipsCovered`: rocks of 1, 3, 7, 13 and 28 pieces 1.20 → 1.43, 1.29 → 1.51, 1.41 → 1.55, 1.51 → 1.59, 1.89 → 1.87, so about 28 is where it begins to pay. The wood of versions is 2.35 at 2 and 16, 2.39 at 32,
  2.41 at 64 and 128, against 2.19 without pieces: no bound makes it pay there, and that is what the switch is for.
- Most of the gain is of `skipsCovered`, which works by whole objects without pieces. The cone and the frustum alone save 5 % of 900 rocks.
- **Pieces of 32, 64 and 124 triangles**, 900 rocks, with `skipsCovered`: 1.25, 1.20, 1.27. The size does not matter here.
- **Pictures**, `tools/bench pictures --meshlets`, GTX 1650, 2026-12-25: in the seven scenes above to leave pieces out changes no bit. Triangles drawn of the cut meshes, whole → by pieces, thousands: `street` 1118 → 756, `street-finest` 9207 → 3691, `dense-pillar` 1025 → 217,
  `dense-knots` 220 → 169, `dense-knots-finest` 3840 → 1076, `dense-ground` 2000 → 251, `dense-rocks` 1260 → 349.
- **To cut changes the order of triangles**, and by it 2612 pixels of `street`, 94 of `street-finest` and one of `dense-rocks`, of 1 024 000, by 16 of 255 at most; the other four are equal to those that are not cut. Most are panes of cars, one mesh whose sheets are blended in the order of its
  triangles. The uncut meshes with their triangles in reverse differ by as many, 2820, and with only the corners of each turned by none. Times of the same scenes are below.
- The pieces are those of the import, `narrowest` among them, so an imported model gains the same.
- Not measured: on the Deck a command for each piece in place of runs.

### Scenes of bench with the option and without (2026-12-25)
`tools/bench times --meshlets`, for the Deck with `DECK=…`, 12 minutes: ms of a frame of the GPU, meshes as they are → cut and culled by pieces, `skipsCovered` on in both, 1280×800. The last column is the best case of step 1, by its own runs, so compare the percents.

| | triangles | GTX 1650 | | Steam Deck | | the best case, GTX / Deck |
|---|---|---|---|---|---|---|
| `street` | 1.12 → 0.76 M | 6.19 → 5.93 | −4 % | 8.33 → 8.06 | −3 % | none / −4 % |
| `street-finest` | 9.21 → 3.60 M | 17.9 → 14.0 | **−21 %** | 16.0 → 13.7 | **−15 %** | −51 / −33 % |
| `dense-pillar` | 1.03 → 0.22 M | 3.03 → 2.24 | **−26 %** | 4.73 → 4.73 | 0 | −26 / −3 % |
| `dense-knots` | 0.22 → 0.17 M | 1.39 → 1.43 | +3 % | 2.97 → 3.11 | +5 % | −1 / 0 % |
| `dense-knots-finest` | 3.84 → 1.08 M | 4.88 → 3.81 | **−22 %** | 7.80 → 6.75 | **−14 %** | −48 / −26 % |
| `dense-ground` | 2.00 → 0.25 M | 2.31 → 1.64 | **−29 %** | 4.14 → 3.51 | **−15 %** | −37 / −23 % |
| `dense-rocks` | 1.26 → 0.35 M | 3.20 → 2.31 | **−28 %** | 5.02 → 4.67 | −7 % | −31 / −8 % |

- **Worth it** for a dense thing around the eye or before it, and where the finest version is fixed. **Not worth it** for things whose versions follow the distance: a loss of 0.04 to 0.15 ms in the knots, a gain of 0.26 in the street.
- On the Deck pieces save in the pillar 0.22 ms of depth and lose 0.15 in the colour, nobody has looked why, and the passes take the rest.
- `street-finest` is far from its best case, where the meshes were smaller for all that draws them. Here the colour is halved on the GTX 1650, 7.50 → 3.60, while maps of shadows draw whole meshes, 5 to 8 ms each in the frames that draw them.
  That these are the difference is likely and not measured: pieces in maps of shadows are the next thing to look at.
- The CPU of a frame takes some 0.1 ms more on the GTX 1650's laptop, where it is above the noise; on the Deck there is no rule in it.
- **Cutting changes the picture a little** where sheets of glass are blended, for triangles come in another order: 2612 pixels of 1 024 000 in `street`, by 16 of 255 at most, 94 in `street-finest`, 1 in `dense-rocks`, none in the others. Leaving pieces out changes no bit. The import could leave
  meshes alone that only blended materials use, for they are drawn whole anyway: not done.
- **Mesh shaders, step 3, are not begun**: the Deck waits for pixels, the pillar, the ground and the rocks have most of their best case already on the GTX 1650, and maps of shadows come first.

### The RTX 4080 (2026-12-26)
The same `tools/bench times --meshlets`, `skipsCovered` on in both, NVIDIA 595.99.02 at some 2790 MHz. One display is 1280×800, three are 7680×1440. ms of a frame of the GPU, and what the CPU takes more:

| | triangles | GPU | | CPU |
|---|---|---|---|---|
| `dense-pillar` | 1.03 → 0.22 M | 0.464 → 0.289 | **−38 %** | +0.05 |
| `dense-rocks` | 1.26 → 0.35 M | 0.518 → 0.324 | **−38 %** | not above the noise |
| `dense-ground` | 2.00 → 0.25 M | 0.329 → 0.248 | **−25 %** | +0.02 |
| `street-finest` | 9.21 → 3.60 M | 3.03 → 2.34 | **−23 %** | +0.03 |
| `street-finest-three`, three displays | 9.68 → 3.43 M | 4.70 → 4.01 | **−15 %** | +0.03 |
| `dense-knots-finest` | 3.84 → 1.08 M | 0.533 → 0.490 | −8 % | +0.03 |
| `street-three`, three displays | 1.83 → 0.97 M | 2.59 → 2.63 | +1.5 % | +0.06 |
| `road-noon`, from the seat of a car, three displays and mirrors | 0.120 → 0.117 M | 4.47 → 4.55 | +2 % | +0.06 |
| `street` | 1.15 → 0.78 M | 0.839 → 0.871 | +3 % | +0.07, hardly above the noise |
| `dense-knots` | 0.22 → 0.17 M | 0.174 → 0.223 | +28 % | +0.04 |

- **As on the GTX 1650, only stronger**: worth it for a dense thing at the eye or a finest version that is fixed. Where versions follow the distance it is a loss of 0.03 to 0.09 ms, the price of the passes, for this card draws half a million triangles in less.
- **From the seat of a car it wins nothing on this card**: `road-noon` has 120 thousand triangles for 11 million pixels, and pieces leave out 2 % of them.
- In `street-finest` the colour is 1.25 → 0.50 and the maps of shadows as they were: they are the next thing to look at here too.
- Pictures on three displays, as on one: leaving pieces out changes no bit, cutting changes the order of triangles and by it 4477 pixels of `street-three`, 426 of `street-finest-three` and 16 of `road-noon`, of 11 million, by 35 of 255 at most.

### What the option costs while it is off (RTX 4080 and Ryzen 9 5950X, 2026-12-26)
Against the engine as it was before meshlets, by turns. **`hasMeshlets = false`**: the same commands, barriers, buffers, images, shaders and pipelines, in the same order, in frames of 23 scenes of `bench`; the same bytes of prepared files; the same picture. Times differ by less than can be seen:

| | change |
|---|---|
| GPU of a frame, 55 scenes of `tools/bench times` | the median 0.0 %, 22 dearer and 24 cheaper |
| CPU of a frame, the same scenes | the median +0.4 %, 32 dearer and 23 cheaper, each ±2 to 15 |
| 200 small prepared files read by one thread, 12 pairs | +0.2 % |
| a large one from `app.load` to the picture: a scan of 48 MB, a tree of 89 MB | −2.4 %, +0.1 % |
| the first start of an app, the driver's own cache empty and full, 20 pairs | +0.4 ± 1.5 %, +0.4 ± 1.2 % |

Not measured well enough to say: `add` and `move` of 100 000 objects, one small model from `app.load` to the picture (the best runs are 3 % apart, the others up to 24 either way), a world that comes and goes.

The lightest frame, `town` of 221 µs of the CPU, was looked at by passes, 29 pairs: +1.7 ± 2.8 µs, a little in each pass, those that know nothing of pieces among them; `commands` alone is surely dearer, by 0.26 µs of 2.45, and nobody knows why.

**`hasMeshlets = true`, `cullsMeshlets = false`**: a frame takes the same within 2 %. A file is 1 to 3 % larger and as much as 5 % slower to read, an import takes 4 to 27 % longer. The passes of pieces are made with the first model that goes by them, or all beforehand, as other shaders: `scene/DESIGN.md`, 6; how long that takes was not measured.
