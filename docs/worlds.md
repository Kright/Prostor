# Large worlds

A world larger than the memory of the card, places far from zero, things hidden behind others. What of it is built: section 9.
Times are of the RTX 4080 with a Ryzen 5950X, 2026-12-24, with other load on the machine, unless the Steam Deck is named. What is an estimate says so.

## 1. What was measured first

**A model from a file to its picture**, 161 MB of the card (56 MB of meshes with their versions, 106 MB of BC7 images), 120 frames a second:

| Part | glTF, images cached: today | One prepared file |
|---|---|---|
| read | 90 to 160 ms | 104 to 128 ms, 44 to 60 into memory that is there already: the rest is the zeroing of new memory |
| meshes prepared, images from the cache | **5200 to 6000 ms**, nearly all of it meshes | 5 to 6 ms, the check of the indices |
| copied to the scene | 83 to 116 ms | 83 to 91 ms: ten submits of 16 MB, `loadedBytes`, are 83 |
| added, drawn, done by the GPU | 18 to 38 ms | 17 to 34 ms |
| the longest turn of the loop meanwhile | 2 to 23 ms | 1.5 to 4 ms |
| **all** | **5.4 to 6.3 s** | **0.23 to 0.26 s**, 0.15 s for 100 MB by proportion; from the SSD as fast as from the cache of the system |

**From afar little of a model is enough.** Without the two finest levels its images take 1/16 of the memory, without three 1/64. Each coarser version of a mesh halves it: 48 MB, 24, 12, 6, 3.

**What makes a frame long while a world comes:**

| What | Time |
|---|---|
| a buffer of geometry that doubles | at 435 MB a frame of **18 ms** of the GPU, and 1165 MB taken for that moment; at 822 MB 2326 MB taken. All closed, 1552 MB stay taken |
| a `LampGrid` of 10 000 lamps put anew | 7 to 11 ms of the CPU (`light/DESIGN.md`) |
| 4000 trees that come 400 m ahead, three displays, shadows of the sun | a frame of 4.9 ms of the GPU where 3.1 is usual; 500 trees 3.8. As they go 3.7 |
| the same around the eye | 6.7 ms: over twice the usual, so things must come far away |

**A pool with holes**, meshes of 100 vertices up to the largest, 100 000 takes, four runs. With a largest mesh of 0.3 % of the pool the first fit refuses 0.8 % of the first 5000 at 85 % full and 12 % at 90 %; **the shortest hole that is long enough** 0.00 % and 1 to 2 %, so the pool takes that one.
With a largest of 3 % it is the other way: 2.7 % at 80 % full against 0.9 %, and both have room at 70 %.

## 2. What a game sees

A `WorldPart` is a named box and what stands in it: files with their places, and functions that make a model. `WorldStreamer` holds the parts, and each frame is told who looks. It is of the upper level, beside
`ModelLoader`, over the same `Scene`; a program that does not take it pays nothing, and `app.load` stays for what is always there: such models count towards the limits and are never thrown out.

**A car in a world of tiles.** The list of parts is read whole: a box and names of files, some hundred bytes a tile.
```scala
val app = new ProstorApp("Drive", 7680, 1440, sceneLimits = SceneLimits.ofCard())   // or its bytes, objects and materials by number
val world = app.world                                             // refused without `sceneLimits`, with this line
for (tile <- tiles) world.add(WorldPart(tile.name, tile.box, PartFile(tile.file, tile.place), PartFile(post, tile.posts)))
while (app.nextFrame()) {
  val viewpoint = app.look(state.head, displays).copy(forecast = state.velocity)
  world.follow(viewpoint)                                         // decides; what has come stands in the scene from here on
  for (part <- world.arrived; posts <- part.nodesOf(post)) app.lights.add(lamp, posts, "lens")   // they go with their nodes
  app.draw(viewpoint)
}
```
**A flight** over land that a function makes, 256 km and more: a `CellWorld`, which asks for small squares around the eye and for wide ones far away (`loading/README.md`):
```scala
new CellWorld(app.world, "hills 1", cells, CellForm.doubling(side = 500, most = 32_000), box = land.box)((cell, form) => ArraySeq(PartModel(middleOf(cell))(land.model(cell))))
```
**An editor.** What is worked on stays, whole, and is made anew in place; the old one is shown until the new one stands:
```scala
val part = world.add(WorldPart("yard", box, PartModel()(yard.model)))
part.isKept = true                                                // never coarser, never thrown out
if (yard.isChanged) part.remake()
```
Before a race or after a jump a program waits as it likes: `world.isSettled` is true when nothing more is to come, and nothing is on its way for parts that were closed.

Not taken: **`finer` as a field of a part**, by name: each program would write the tree, the sea and the failures again. **Callbacks** "a part has come": decision 25a. **A grid of tiles as the only form**: a track is a ribbon, a town a list, an editor one yard; a grid is a line of the program that makes parts.
**Physics through the streamer**: its radius and its data differ; a program reads the colliders of the same file by `app.work`.

## 3. What is loaded and what is thrown out

**One number a part: its grain**, the metres that a pixel covers at the nearest point of its box: `distance × pixelAngle`. **A file is one on the card**, however many parts name it, as fine as the nearest of them needs. From the grain follows all:
- an image needs the level whose texel is no smaller than the grain (the import writes how many metres a texel of each image takes, at the finest of its uses);
- a mesh needs the version that `LodByError` would choose there, and those coarser;
- a square of a `CellWorld` gives way to finer ones by its distance alone, `until` metres of each form: what is right for a street is known to who made it, and no error of a net tells that.
- A pixel of three displays is some 0.4 mrad, so a texel of 2 mm is needed within 5 m only: the finest level, 3/4 of an image, is seldom wanted at all.
- **The distance is taken to the way ahead**: from the eye to where `forecast` leads in 2 s. At 80 m/s that is 160 m, and 100 MB come in 0.15 s.
- **Two bounds, not one**: a level is asked for at its grain and may go at twice that, or things at the bound would come and go. Grains go in steps of √2, or each metre of the way would change some mesh.
- **What is no more wanted stays while there is room**, and goes when another needs its place, the farthest beyond its want first. Coming back costs nothing.
- **When all that is wanted does not fit** into 85 % of the geometry, 90 % of the images, the objects and the materials of `SceneLimits`, all distances are multiplied by one factor, in steps of √2, until it does. `world.coarser` tells the factor, 1 when all is well, and it is told once in words. A load that the scene refuses for its holes makes what is not wanted go, then all coarser, and is given up at last until the viewer has gone on: asked for again and again it kept a world from ever being settled.
- **Beyond `seenTo`**, 20 km by default and nearer by `coarser`, a part is not wanted at all.
- What is not there at all is loaded first, then what is the most too coarse.
- The rule is a `StreamRule`, a trait of one function from what is known of a part to its grain; a program gives its own, as with `LodRule` (decision 25). The streamer is a helper: the scene itself never drops anything.

Not taken: **feedback of the GPU about seen levels**: a frame or two late, and turns of the head would load; the distance alone is ready for all directions, as mirrors, shadows and rays need (decision 14).
**Only what is in a frustum**: the same. **Least recently used**: at a shortage it throws out what is needed next. **Radii in metres for each kind of thing**: many numbers to tune, and wrong for another display.

## 4. What is shown while a thing is not there

- **A part comes when all of it is there at its coarsest**: versions of meshes to about 1/16, images to 128 pixels, 22 KB each. That is 1 to 3 % of a world, so it reaches far and comes first.
- **Finer data make no new object.** The table of versions has a place and an offset for each version (`LodVersion`), so the row of a version that is not loaded draws the finest one that is.
  When it comes, the mesh gets a longer range, its rows are written and the old range is given back. Objects, the chosen LOD and shaders know nothing of it, and displays, mirrors, shadows and rays agree by themselves.
- **An image gets finer by a new image**: all levels are copied to it, and the rows of its materials get its index. The old one dies by decision 3.
- **A square stays until all finer ones in it are there**, and comes back before they go. The change is at once, in one frame. A coarser one is kept, hidden, as long as anything finer in it is there: with sides that double that is a third more than what is seen, and the way back is never waited for.
- **What is late is seen as coarse, never as a hole**, but for a part that has nothing yet and no coarser one; `world.missing` counts those. A file that cannot be read is thrown by the next `follow`, or taken by `onFailure`; the rest of its part stands, and `part.remake()` tries again. A prepared one that is spoilt is made anew without a word.

Not taken: **sparse images**: pages of 64 KB, binding by a queue, slow on some drivers; a new image costs a copy of 1/3 more. **A soft change to a finer image**: a number more in each material and a clamp in
each read; the level comes before it is needed, so there is nothing to soften; to be looked at in motion. **A magenta box for a part on its way**: in a large world it is no error but the ordinary case.

## 5. Budgets

**On the card**, for 3 GB at 7680×1440 with 4 samples; the first line is measured, the others are limits:

| What | MB | How it is kept |
|---|---|---|
| targets 684, sun 105, lamps to 128, glare 32 | 950 | by the settings of the picture; the streamer has no say |
| images | 1300 | a sum of bytes. 1 in 10 stays free for an image that is replaced, for both live a frame or two |
| geometry | 500 | **buffers of a fixed size, made at the start**, filled to 85 %. A mesh of a part takes at most 0.3 % of them, some 25 000 vertices: larger ones are told by the import and are to be cut, which culling likes too |
| structures of rays | 100 | what is built for versions in use, within its own radius |
| free | 220 | for the driver, holes in blocks, others |

- `SceneLimits` is given at the start; without it a scene grows by doubling, as now. New limits while a program runs are a new buffer made beside and one long frame (decision 27). Its `vertexShare` parts the bytes between vertices and words, indices of both widths and colours in one buffer: 0.6, for vertices take 38 % (rocks with ten versions) to 88 % (trees) of the models of `tools/models`.
- The limits are the program's. `device.allocator.heaps` tells what the driver would allow; a program may ask it at the start or once a second. The streamer does not follow it: decision 25.
- **Nothing refuses at the end of the memory**: what finds no room goes silently to the memory of the computer, up to 2.5 GB in the scene `world` of `bench`, and the card reads it over the bus; an error comes when that is full too. So the streamer counts its own bytes, and any program is told once by its app (`MemoryWatch`).
- **Slots of textures**: 16 384 by default. An image of 128 pixels has one too, so a world of more images asks for more by `VulkanNeeds.textures`.

**In the heap**: a part 0.5 KB, a node 0.2, an object that stands alone 0.4, a forest nothing for each tree. Streams of meshes and images never: they go from the file through native memory to the card. No mesh is kept
for picking: it reads a file again. **Beside the heap**: 4 readers of 4 MB, used again and again; new memory each time cost 60 ms of 161 MB.

Not taken: **buffers in pieces of 64 MB, more as needed**: a draw call for each piece in every bucket and view, for `drawIndexedIndirectCount` has one index buffer. **Moving meshes to close holes**: at 85 % there is no need.

## 6. Files, threads, and those who keep something of their own

**A prepared file**, `PackedModel` of `prostor-import`: nodes, materials, boxes, and the streams as they lie in memory, vertices and indices from the coarsest version on, all meshes by one order of errors, so a coarse one is a beginning. It is a cache:
made from glTF at the first load or by a tool beforehand, named by its source's path and the version of the format, good while the hashes of its sources are, never the only copy. **Images stay the KTX2 files of `ImageCache`**, named by content, each once however many
parts use it; KTX2 has its smallest level first, so a tail is a beginning too. Files are read, not mapped: mapped was 0.10 s faster of 0.25, but a file cut short under a map kills the process.

Not taken: **one file for a whole world**: an edit rewrites it, and images would repeat. **Compression** (zstd, meshopt): the SSD gives 5.5 GB/s and the frame takes 1.9; it is for the size of a download, later.

**Threads.** The engine starts none (decision 4). What is wanted is reckoned beside the loop (`WorldPlanner`), when the viewer has gone a metre or something has come: it looks at every part. `follow` runs on the thread that changes the scene, and gives at most 4 tasks to the executor, coarse ones first. A task reads, checks,
copies to the scene and waits for room among the 16 MB of a submit. What is ready enters the scene in `follow`, one thing after another, till `mostSeconds` of the loop are over, 0.5 ms; the first in a frame goes on in any case. Closing is as cheap (0.3 to 0.6 ms for the model of section 1), and never closes a shared `Arena` on the loop, which stood by them for up to 13 s (`vulkan/DESIGN.md`, "Lifetime"). Pipelines of new kinds of materials are compiled in the task, before the part comes.

| Who | What a world that comes and goes means to it |
|---|---|
| **LOD** | chosen as ever, by error and distance; a version that is not there is drawn by a coarser one (section 4) |
| **materials** | rows of a table, of a fixed size; equal images are one, found by the name of their content and no more by the object in memory, for two files are two objects |
| **maps of the sun and of lamps** | a part that comes is a change of what stands still: the rectangles it covers are drawn anew. A finer version that comes changes a map only where it was already chosen and lacked |
| **lamps** | hang on nodes of parts and go with them. the grid of those that stand is filled on another thread, so those of a part shine a few frames after it comes: `light/DESIGN.md`, section 1 |
| **structures of rays** | built for versions in use, within 130 000 triangles a frame, as now. A version that is not loaded asks for that of the one it draws; a row written anew forgets its own, or a ray would hit the coarse one for ever |
| **live meshes, bodies that move** | belong to the program, by `app.load`, not to parts |

## 7. Large distances

**The records hold.** The same street, moved by 10, 50 and 200 km, gives the same picture to the last bit by day without shadows and at night with 48 lamps and theirs. With shadows of the sun 7.5 % of pixels differ, 2.9 % by more
than 1 of 255: the same as after a move of 64 m (8.1 and 3.7 %), for the texels lie elsewhere on the ground. Moved by a part of a metre it differs in 0.03 to 0.05 % of pixels, at 0 km as at 200.
**Depth holds**: of two sheets 1 cm apart, seen at 10° from 1, 10, 50 and 200 km, the upper one wins everywhere; at 3 mm it fails at 200 km alone, and there by the order of drawing.

So nothing is to be done for precision. What a large world must keep to:
- **The vertices of a mesh lie within 1 km of its zero** for 0.06 mm; a square of ground of 256 km errs by 8 mm, and is seen from where a pixel is metres.
- **Shadows of the sun end 8.7 km from the eye.** A mountain of 1500 m throws one so long by a sun at 10°; a flight may want one more level, 14 MB.
- **The world is flat and the sky is not**: the ball falls away by 8 m at 10 km, 196 m at 50, 3.1 km at 200. A driver does not see it. From 10 km up the horizon of the ball is 3.2° under the level, the edge of flat ground of 128 km 4.5°: a flight sees a strip of the planet of the sky between them, and far mountains too high. The parabola of decision 16 is the cure, a step of its own.
- **`seenTo` belongs where the air hides things**; a flight in clear air sets 200 km and pays by parts of 32 km and more.

Not taken: **an origin that moves**, **double in shaders**, **a depth buffer in two ranges**: there is nothing for them to mend.

## 8. Is hiding worth it?

What a frame would save if nothing hidden were drawn, and what Hi-Z finds of it by balls against a pyramid of the finished depth, 4 samples:

| Scene | Triangles in the frustum, of them not seen | A frame of the GPU, ms | Without all that is hidden | Without what Hi-Z finds |
|---|---|---|---|---|
| `street`, 1280×800 | 1.67 M, 52 % | 0.63 | 0.35 | 0.46 |
| `street-three`, 7680×1440 | 3.3 M, 61 % | 3.1 to 3.5 | 2.1 to 2.3 | 2.2 |
| `cabin-three` | 0.15 M, 13 % | 5.8 | 5.8 | 5.8 |
| a dense town, three displays (made for this) | 15 M, 99.9 % | 3.6 | 0.9 | 0.95 |
| the same from 150 m up | 19 M, 85 % | 5.1 | 2.2 | 2.9 |

The scene and the eye stood still: what a move uncovers is drawn in the second part, at the price of drawing it there. The pyramid itself costs 0.22 ms at 7680×1440 and 0.02 at 1280×800, a second culling 0.01 to 0.04.

**Worth it, but last.** With its price it gives 1 ms of 3.5 in a wood and 2 to 2.4 in a town, nothing from a cabin whose frame goes to mirrors, glass and light, and it does not help the goal here, no late frame: a frame is long by what comes, not by what is hidden.
**Built and measured** (`scene/DESIGN.md`, section 4): `street-three` 0.5 ms less, 0.4 to 0.7 by the run, and not the 0.8 to 1 of the table, for the pass of depth, 1.45 ms when the table was made, is 1.15 to 1.3 now: there is less to save; the town 1.9 less, `cabin-three` 0.2 more. On the Deck the street 1.4 ms less, the town 5.3; the pyramid and the second culling take 0.1 to 0.13 there, with the resolve of depth some 0.25, and not 0.3 to 0.5. So a setting, on by default, off without a cost.

How: `prepass` draws what was seen in the last frame, makes the pyramid, culls all by it and draws the rest; colour is drawn once, by equal depth. With what boxes hid taken away the picture was the same to the last bit in each scene. Balls are enough: boxes save as much within the noise, and need a record more. "Seen last frame" is only a guess about the order, so no history enters the picture (decision 22). For the displays alone: mirrors and shadows are drawn as now.

Not taken: **occlusion queries**: an answer a frame late, a draw for each object. **Rooms and portals, sets of what is seen from where**: work for the author of every world, against decision 23 in spirit.

## 9. Steps

Each is merged alone; **A**, **B**, **C** and **D** begin side by side.

| Step | What | Done when | After |
|---|---|---|---|
| A1, **built** | `PackedModel`: written, read, used by `app.load` as its cache (`import/DESIGN.md`) | the model of section 1 is there in 0.3 s and not in 5.4; the same picture to the last bit; a file cut short, or of another version, is made anew | |
| A2, **built** | images shared by the name of their content | two files with one image take its memory once, in any order of closing | A1 |
| B1, **built** | `SceneLimits`: geometry of a fixed size, a refusal by name | 1000 models come and go at 85 %, and the memory taken does not change by a byte | |
| B2, **built** | an image begins at a tail and gets finer; a mesh from its coarsest versions; rays forget: `LeveledModel` (`loading/README.md`) | the picture after the last level is that of a whole load to the last bit; displays, mirrors, shadows and rays agree at each level | A1, B1 |
| C1, **built** | `world` in `bench` (`bench/README.md`, numbers in `bench/DESIGN.md`). **The numbers to beat**, whole prepared models within 600 m, are in a table of the latter, a row for each step | it runs with whole models, nothing is late, and after the jump all is there in 0.2 s | |
| C2, **built** | `WorldStreamer`: parts, grain, forecast, limits, `arrived`, `left`, `isKept`, `remake` (`loading/README.md`) | **the goal: `world` with `heapBytes` of 3 GB, no frame over twice the median**, but for the jump. **Met** on a quiet machine: 17 ms the longest in the drive, 8 in the flight, 17 to 25 at the jump, of 8.3 (`bench/DESIGN.md`) | A1, B1, C1, C5 |
| C3, **built** with C2 | the streamer asks for levels and not for whole models | the same drive in 3 GB with `coarser` = 1, nothing late: so it is, by 1.8 to 2.3 GB of ours | B2, C2 |
| C4, **built** | `CellWorld` in `loading`, `sbt hills`, and `prostor-scenery` upon it | flights over 24 × 24 km up to 20 km high, with jumps to anywhere in it, with makers that are slow, fail or have nothing: no hole and nothing twice in any frame; some 1000 squares held in 60 km, 1400 in 300. Not measured: frames over twice the median | C2 |
| C5, **built** | the grid of standing lamps on another thread, rows of lamps and maps kept on the GPU, `LampMaps.plan` through arrays (`light/DESIGN.md`, section 1) | a thousand lamps come among ten thousand within 1 ms of the loop: 0.5 when the JVM is warm, 3.7 in the first ones, it was 11.3; ten thousand that stand 0.3, it was 1.6 | C1 |
| D1, **built** | Hi-Z in `prepass`, a setting (`scene/DESIGN.md`, section 4) | the same picture to the last bit; a scene with nothing hidden at most 0.3 ms more; measured on the Deck. **Not met**: `street-three` at least 0.8 ms less, it is 0.5 | |
| E1 | the parabola, in the one function of places and in the culler | the edge of far ground meets the horizon of the sky from 10 km up; nothing changes within 1 km | C4 |

## 10. Decided

1. **Prepared models are kept in the cache of the engine**, as images are: about as much of the disk again as the world, within a bound that the program gives, 20 GB else. Without it nothing streams: 1.3 M triangles take 5 s to prepare.
2. **When memory is short all grows a little coarser**, by one factor: the near ground loses its finest level first, which few see at speed, and nothing pops far away. The rule can be replaced.
3. **Hi-Z comes after streaming.**
4. **The parabola waits for a flight.** Rays, flat mirrors and picking do not pass through it, so within 1 km it must be nothing.
