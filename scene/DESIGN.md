# prostor-scene: how it is made

For who changes the module; who uses it reads `README.md`. Stands on `prostor-view` and `prostor-model`. Objects stay on the GPU, changes alone travel, the GPU culls and draws.
Not built: a depth in place of the prepass on one display (section 9), mirrors in mirrors, skins of glTF.

## 1. Classes, and a frame by hand
| Class | What it is |
|---|---|
| `Scene` | joins the rest; `SceneModel`, `SceneNode`, `SceneMaterial`, `SceneParameters`, `LiveMesh`, `SceneSelection`, `SceneDraws` are what a program holds |
| `SceneTables` | what stays on the GPU: `GeometryPool` (meshes: `PooledMesh`, `PooledStreams`), `MaterialTable` (rows, textures, samplers), a `ParameterTable` for each type with parameters, `ObjectTable` (slots, buckets, spheres on the CPU; `PartList`); their buffers as one list reads them are `SceneBuffers` |
| `RangePool`, `GrowingBuffer`, `RecordChanges`, `UnsentChange`; `NodeMoves`; `OneWriter` | section 3: numbers, buffers, records in use; places of what has moved; the one thread that changes a scene |
| `SceneLimits`, `GeometrySize`, `ImageBudget`, `SceneLimitException`, `SceneLevels` | section 3, "Limits" and "Versions and levels that are not there" |
| `ModelBones` over `BentMesh`, `BoneBoxes` and `BonesPass` | the pose of a model, section 7 |
| `LodRule`, `LodByError`; `NodeLod` with `LodRange` and `VersionsBall`; `SceneCuller` with `VersionsPass`, `CullPass`, `StartsPass`, `CommandsPass`, `BlendedPass` | section 4 |
| `DisplayCover` out of `DisplayCovers`, with `DepthPyramid`, `PyramidPass`, `PyramidView` | what is behind other things, for each set of displays |
| `MeshletPasses` with `MeshletShaders`; `MeshletBuckets` of a selection, `MeshletDraws` of draws, `VersionMeshlets` of a pool | "Pieces of a mesh" in section 4 |
| `ListOwnedPool`, `ScratchBuffer` | buffers that live as long as a list |
| `BlendedObjects` of a selection, `BlendedDraws` and `BlendedOrder` of draws | glass, sorted |
| `MaterialType` (`MaterialParameters`, `VertexMovement`), `SceneGlsl` (all shaders, `ScenePush`), `MaterialPipelines` with `SwitchablePrograms`, `LitPrograms`, `LitPipelines`, `PipelineVariants` | section 6 |
| `ScenePipelines` (`DrawKind`, `SceneMirroring`, `MetByScene`), `SceneBackground`, `SceneDrawer` | what is made when: section 6; the calls of drawing |
| `SceneLighting`, `PlainLighting`, `FrameLight`; `SceneReflections`, `SkyReflections` | the two openings, section 5 |
| `SceneMirrors` over `MirrorFinder`, `MirrorRows`, `MirrorView`, `MirrorShape`, `MirrorAim`, `MirrorParameters`, `SeenGlass` | "Mirrors" in section 5 |
| `CasterTrack` over `CasterMotion`, `CasterChanges`, `FrameCount`; `CasterHeights` | what a map of shadows has to draw anew; between which heights all that casts stands |
| `ShadowCuller` with `ShadowDraws`, `ShadowView`; `ShadowMapOwner`, `ShadowMapCounts`, `ShadowImage` | what each map of shadows sees, of any owners, in one pass: `light/DESIGN.md`, 4 |
| `SceneQuestion` with `AskedView`, `SceneExplainer` (`DepthTest`), `SceneExplanation`, `SceneCounting`, `SceneCounts`; `SceneViews` of each `SceneView` (`ViewStop`) with `ViewPipelineSet`, `ViewNumbers`, `ViewPainter` | section 8 |
| `ScenePick` with `SceneHit`, out of `ScenePicker` with `PickPicture`, `PickedLayer`, `PickPipelines`, `PickAnswer` | what is under a pixel, section 8 |

**What a program holds, gives or gets is in `scene` itself**, a shape of a mirror and an answer of `explain` too. Below it, how it is made: `gpu` (tables, pools, records of things), `cull` (passes of culling, versions, pieces of meshes),
`pipeline` (what is compiled, when, and the calls of drawing), `mirror`, `question` (section 8), `bones`, `caster` (what moves in maps of shadows, what culling reads of a map).

```scala
val scene = scope(new Scene(glsl, PlainEnvironment(sky, ground, sun), HdrPicture.formats(samples = 4), LodByError(pixels = 1.0)))
val carLoaded = scope(scene.load(carModel))                                 // load: any thread; carModel is prepared by prostor-import
val car = scene.add(carLoaded, state.pose)
val wheel = car.node("wheel_fl")                                            // by its name in the model
val brake = carLoaded.material("brake")
val forest = scene.add(scope(scene.load(treeModel)), trees)                 // trees: FlatArray[Placement], ten thousand of them

frames.await()
scene.move(car, state.pose)
scene.move(wheel, state.wheelPose)                                          // relative to the car, as in the model
scene.emit(car, if (state.isBraking) 1 else 0, brake)                       // of this car, not of others of the same model
val head = state.headPosition
val viewpoint = Viewpoint(head, monitors.map(m => ViewGroup(Camera.through(state.pose.sandwich(m.screen), head), m.x, 0, m.width, m.height)))
frames.frame { list =>
  val seen = scene.select(list, viewpoint)                                  // changes go up (no step to forget); LODs, once for all displays
  val draws = scene.prepass(list, seen, picture)                            // culls each display, draws depth
  scene.opaque(list, draws)                                                 // and the environment where nothing stands
  myOwnPass(list, draws.views(0), picture)
  scene.blended(list, draws)                                                // glass, over all that is behind it
  picture.resolve(list)
}
```

One display is `Viewpoint(camera, picture)`. What an app does by itself:

| Call | What it does |
|---|---|
| `prepare(formats)` | before drawing into another kind of picture, or into maps of shadows, on any thread; before the first too, if the scene was made with `formats = null` |
| `mirrors.draw(list, seen, picture)` | mirrors, section 5 |
| `prepass(list, seen, picture, groups, ViewKind.Mirror)` | the same for other eyes; `opaque` and `blended` take what it gives |
| `new Scene(…, lighting = …)`, `opaque(list, draws, light)`, `lens(node, lamp, material)`, `groupOf`, `trackCasters`, `framesToRest` | lamps and shadows, section 5 |
| `explain(viewpoint, picture, node)`, `count(viewpoint, picture)`, `pick(viewpoint, x, y)`, `views` | section 8 |

- `load` copies geometry and textures and makes the pipelines of its materials; then the arena of the model may be closed. An image lies on the card once for all models that have it, from whatever file: images
  are equal by `TexelImage.content`, which the import gives, and one made by hand without it is equal to itself alone. It goes with the last model.
  So **nothing is compiled while drawing**. A mesh or an image that several models hold as the same object is there once. Equal materials of one model have one row, those of two models never, or `change` on one car would repaint another. A loader that awaits `uploaded` of one model before the
  next bounds the memory that waits for the card. Beside frames `load` waits, that no submit has more than `needs.loadedBytes` to copy (`vulkan/DESIGN.md`).
- **Threads**: `load` from any. Everything that changes the scene, `select` too, by one thread at a time (noticed breaches are refused, there is no lock). `prepass`,
  `opaque`, `blended` read only `seen` and `draws`, which hold what they need, so the writer may go on meanwhile. Both live as long as their list.
- **Who owns buffers**: a `SceneSelection` owns `chosen`, a `SceneDraws` bits, counts, commands and lists, so panes, or displays and then mirrors, stand side by side in
  one list. They come from pools and go back when their list is done or given up: two or three sets live with two frames in flight. The pools watch the list and keep
  its ticket; `closeLater`, planned first, makes an object at every call.

## 2. Records on the GPU
| Record | Bytes | Fields | Read by |
|---|---|---|---|
| `ObjectBounds` | 32 | `metres` ivec3, `radius`; `inside` vec3, `chain`: first `LodVersion` (19 bits), bucket (8), kinds of views that see it (5) | LOD, culling: every object, every frame |
| `ObjectPlace` | 48 | `metres` ivec3, `material`; `inside` vec3, `scale`; `rotor` vec4 | vertex shaders of all passes, for what is drawn |
| `ObjectExtra` | 16 | `emission` Float, `group` Int (exclusion group), `lens` Int (whose light it glows with, or none), `colors` Int (shift to the vertex colours, or none) | the colour pass alone |
| `ObjectLod` | 48 | the `LodRange` in which it is drawn, `detail`, `band` and four distances of a `NodeLod`, infinite for none, the slot of a `VersionsBall`, its number among nodes that are versions; written and read once a node of the scene has had one | LOD |
| `LodVersion` | 16 | `error` as a share of the radius, infinite at the end of a chain, `firstIndex`, `indexCount`, `vertexOffset` | LOD, making of commands |
| `MaterialRow` | 96 | first 48 for coverage: `uvX` vec3, `opacity`; `uvY` vec3, `threshold`; `baseColorMap`, `samplers` (8 bits a map), `own`, `flags`, whose upper 8 bits are `diffuseRoughness` and the next 8 `specular`. Then `baseColor`, `metallic`; `emission`, `roughness`; `normalMap`, `surfaceMap`, `emissionMap`, `through`: `transmission` of glass as a float, or, with the flag `Thin`, `diffuseTransmission` and the roots of its colour in 8 bits each | cut-outs in the prepass read the first 48, colour and rays all |
| vertices | 12 + 16 + 4 | the three streams of `prostor-model` as they are; colours only for meshes that have them | depth reads 12 |
| `DrawnObject` | 4 | object (28 bits), share of the switch in eighths (4); `gl_InstanceIndex` is a place in this list | vertex shaders |
| `ChosenVersion` | 4 | the number of a `LodVersion` (20 bits), eighths that belong to the next one (3), whether that is nothing (1), whether the others are nothing (1); the number 0 for a thing past its end or before its begin | culling, shadows, rays |
| `CullView` | 112 | six planes from the origin (an absent one is always inside), `list`, `kind` (display, mirror, shadow of what is still, of what moves, ray), `Pad[8]` | culling |

- A record and the GLSL that takes its bits apart lie in one file: `ObjectBounds.glsl` has `firstVersionOf`, `bucketOf`. A number too large for its bits is refused by name.
- An object is one part of a node at one place. Its bounds hold the centre of the sphere, not of the pose, so the culler needs no rotor. 96 bytes an object.
- A chain ends with a record of infinite error. Chain 0 is empty: a zeroed, hidden or removed object is simply never drawn. After the chain of a mesh stand
  chains of one version each, two records, for `fixVersion`.
- Refused by name: over 2²⁶ places in the lists of one `SceneDraws`, objects × lists (`gl_InstanceIndex` carries one bit more, the coarser side of a switch, and
  multiview promises 2²⁷ − 1), 32 lists of one `SceneDraws`, 2¹⁹ versions, 255 buckets, 8 samples.

## 3. Pools, changes, removal
- `RangePool` hands out ranges of numbers, the shortest hole that is long enough, neighbours joined; what follows the last range is no hole, so a pool has a limit and no size: `end` says how long
  its buffers must be. `GrowingBuffer` is a `VulkanBuffer` or a `VulkanIndexBuffer` that doubles in `reserve`: positions, surfaces, versions, materials, and one for all that
  is counted in words of four bytes: indices of 32 bits, those of 16 by two in a word, colours; `ObjectBounds`, `ObjectPlace` and `ObjectExtra` share one range. Vertices are numbered through the pool, so one call draws many meshes.
- **Growth** waits for nobody. The next `select` asks for `complete(list)`: the list copies what the new buffer lacks from all before it, and uses that one from then on.
  The old ones stay until this list is done, and until then every upload goes into all of them: so it does not matter whether it reaches the GPU before the copy or
  after it. Rejected: fresh ranges from the new part only, until the copy is recorded; uploads of a submit run before its lists, so a hole filled between the recording
  and the submit was overwritten. All live for a frame or two: a program that knows its sizes gives them, `room = SceneSizes(…)`.
- **A list given up after `select`** takes its copies and changes with it, so who gave them watches it (`list.watch`). `GrowingBuffer` marks what it copies with the list:
  `submitted` lets the old buffers go, after `givenUp` the next `complete` copies again. `RecordChanges` keeps what it gave to a list as a batch until
  `submitted`; after `givenUp` the next list gets of it what no later change has overtaken, whatever became of the lists between.
- **Lists that `select` are submitted in the order of their `select` calls**, and one given up takes with it those that called after it: they read what it was to bring. A
  submit refuses anything else by name (`VulkanListOrder`).
- **Fresh ranges** are filled by `device.uploads` from the loading thread. **Records in use** are changed by `RecordChanges[T]`: a list of (slot, record), a second
  change of a slot overwrites the first, and `RecordChanges.scatter(list, kinds)` puts all kinds into place in one bracket, a dispatch each. A copy region each is expected
  to cost too much for thousands. A slot whose next record comes by an upload is `forget`-ed when it is freed, or a change still waiting would land on that record.
  Changes are made by the one thread that changes the scene.
- **`SceneTables`** holds what stays on the GPU between frames; `update(list)` walks the moves, completes the buffers and scatters. A loader may make a buffer longer
  right after it: `select` asks each for `complete(list)` once more and **the selection holds what it got, until its list is done**. Whoever culls or draws by a selection
  takes them from it and never asks again: by then the writer may have given the copy into a longer buffer to the next list, which runs later, and this one would read
  what nobody has written (tried: the GPU hung, llvmpipe crashed).
- **Slots of one `add` are given mesh by mesh**: a forest or a town of one file takes few commands (section 4). Objects added one by one stay as they come.
- `move` marks a node, or one stand of a forest; `select` walks what is marked once, multiplies poses in doubles and writes places and bounds. Cost follows what
  moved, not the scene. That is `NodeMoves`: it tells a `NodeVisitor` the places of a node in blocks of 512, in the order of its slots. No allocation; times in section 9.
- **Trap**: all a record is made of must be made in the argument of `changes(slot) = …`; a pose read into a `val` before it is allocated for each object.
- **Removal.** Slots of objects are written by lists, in their order, so an emptied one is given out at once. What uploads fill (geometry, versions, materials) could
  change under a list already being recorded, so its ranges return through `device.lifetimes.closeLater`; textures do so by themselves. `SceneMemory` tells each buffer
  and texture by name.

### Versions and levels that are not there
A `Mesh` may have its coarse versions alone and tell what is `missing`; an image may lack its large levels. `scene.loadLevels(model, meshes, images)` copies others for a loaded model on any thread, `scene.change(levels)` shows them on the
thread that changes the scene. For who streams; `LeveledModel` of `prostor-loading` does it for a file.
- **A mesh has the numbers of all its versions from the start.** The row of one that is not there draws the finest that is, with the error of its own: so the choice of versions is that of the whole mesh, and no object and no shader
  knows. Displays, mirrors, shadows and rays agree, for all read these rows.
- **Its size is that of the whole mesh** from the start (`MissingVersions`), for culling and for lenses.
- `change` writes the rows as records in use, and the materials that have the images. Ranges and images of before go when the frames that draw them are done. A model that is closed by then changes nothing.
- An image is one for all models that have the same content **and as many levels**, so a model has its own fineness.
- **Shadows** of what changed are drawn anew where it stands, though a map may have needed none of the versions.

### Versions that are ready
A module may have to make something of a version before it is drawn, a structure for rays. It gives the scene its `ReadyVersions` (`Scene.ready`, private to Prostor), and then **`select` draws only versions that are ready, for displays, shadows,
mirrors and rays alike**; the scene knows no more of it than that word. Without it, and where `prepare` gives 0, the pass of versions is the shader it was, to the bit.
- **Which one**, on the card, in the same pass: the one that the distance wants if it is ready; else the nearest of its chain that is, the finer of two as near. So a thing stays in the version it has until the next is made, with no state kept: what is ready and
  drawn is not given up. A soft switch needs both, else the one with the larger share is drawn whole. If nothing of the chain is ready the wanted one is drawn, for a hole in the world is worse than a thing missing in a reflection.
- **What is asked for**: what is drawn, and what the rule wants from 0.9 to 1.1 of the distance, so most versions are there before they are due. Each has a stamp with the time, and what is missing goes into a list that the CPU reads some frames later.
- **Whom it concerns** `ReadyVersionsFrame` says: buckets whose kind is not 0, within `metres`. Asking begins at 1.1 of these metres, or a thing that crosses the border would change there.
- **Maps of shadows are told** when a thing that stands is drawn in another version than before, or they would keep the one it waited in: a coarse panel a little above the fine one is dark spots on the paint, for `framesToRest` frames, and for ever on what never
  moves (a body of 200 meshes put before the eye: 17 153 pixels of 1280×800 off by a tenth, now as with maps drawn anew). The card marks in the list of what is missing the versions that hold something back; once one of that mesh is made `ReadyVersions.changed` has the mesh, and `CasterTrack` tells of its
  things within `metres` in the same frame. What is asked for ahead and holds nothing back is told to nobody. A thing that came to need a version while it was being made is told of when the card's word of it arrives, two or three frames later.
  - Price on the RTX 4080: a cut to four bodies of 200 meshes, `shadows` 0.1 ms for 0.02 in each of the 20 frames that build. A flight of 40 s at 70 m/s over woods with rays, three cuts in it: 5 frames of 2400 with something to tell, the mean of `shadows` 0.01 to 0.4 ms by the leg and at most 0.03 more,
    which is not apart from noise. To tell of every version that is made would be 25 frames and four times as many things.
- **A question** (`explain`, `pick`) chooses as the frames do and asks for nothing.
- **What comes may wait unseen**: `Scene.addWaiting` puts a node there that no kind of view shows and whose versions are asked for all the same; `letStand`, once a frame, shows it when they are ready. It never waits without an end: it stands at once where nothing is `ready`, where no
  frame was selected since the last question, and where nothing of it is asked for. `ModelLoader` does so; `Scene.add` does not, for its caller expects to see what it has added.

### Limits
A world that comes and goes gives the scene its memory at the start, `SceneLimits`; how to choose it is in `README.md`, 7.
- **`SceneLimits.ofCard()`**: half of what the card has free at that moment, 28 % of it for geometry and 1 GB at most, 262 144 objects, 16 384 materials.
- **The buffers of geometry never change**, and nothing of the device is asked for when a mesh comes. Images are a sum of bytes, made and freed one by one.
- **What does not fit is refused** by a `SceneLimitException` from the call that has asked, `load` or `live`, on its thread, before a byte of it is copied: the name of the mesh or the image, what it
  takes, what is free. What came before of the same model goes back, the scene is as it was. By `app.load` the next `nextFrame` throws it, as any error of a model.
- **`fillWith`** is the share of the fullest of the buffers, for one mesh or the sum of many. The pool takes the shortest hole that is long enough: with meshes of up to 0.3 % of it a full
  one of 85 % refused 1 of 180 000, at 90 % it is 1 to 2 of 100, and with meshes of 3 % 3 of 100 at 80 %. `fits` says whether there is a hole for one mesh at this moment; another loader
  may take it, so the refusal stays the last word. Neither makes objects.
- **`returning`** is closed and not free yet: the frames that draw it are not done.
- **Measured** on the RTX 4080, 5000 meshes of up to 1 MB through 500 MB filled to 85 %, 60 frames a second: with limits all memory of the device was 693.3 to 694.1 MB, the last of it what lists write their
  changes into; without them 605 to 1075 MB. A list of draws grows with the most objects that ever stood.
- **`vertexShare`**, 0.6, parts the bytes between vertices and words. A 64th is for versions.
- **`objects` and `materials`**, 16 384 and 1024 by default, are not refused past their counts: the tables and what a list needs for its draws are made for so many at the start, and double when more come, a frame
  of 2 to 9 ms at 100 000. `scene.objectsTaken` and `materialsTaken` are the counts now. An object is each part of each node at each place, 100 bytes, and 64 more for each display in each list that is in flight.
  `scene.reserve` makes that room at any time, for a module that brings a forest piece by piece into the scene of a program that said nothing.

- **One parameter, `room`, is either**: `SceneSizes` that grow or `SceneLimits` that hold. As two, one of them was read and the other lost without a word.

## 4. Culling
| Pass | Runs over | Reads → writes | Once for |
|---|---|---|---|
| `changes` | changed records | transient → records | frame |
| `versions` | all objects | bounds, versions → `chosen`, a `ChosenVersion` each | **viewpoint** |
| `cull` | all objects, all views inside | bounds, `chosen`, views → a bit an object and list, the number of commands for each (list, row, 64 objects) | set of views |
| `starts` | the counts, a group a row | counts → in their place, where each 64 objects begin in the row; the length of each row | set of views |
| `commands` | 64 objects × list | bits, starts, `chosen`, versions → `DrawnObject`s in the places of these 64, a `DrawIndexed` for each version among them | set of views |

Each is a bracket of its own. A row is a bucket of a list, plain or switching: `draws.commandsOf(list, bucket, isSwitching)` and `lengthOf` are what `drawIndirect` takes.
Before them `clearDraws` empties the lengths and, where there is no `drawIndirectCount`, the commands.
- `culler.select(list, viewpoint)` sends the changes and chooses, `culler.cull(list, seen, views, samples)` does the rest. A selection is culled before the next `select`
  of its list that finds the scene changed: after it the records are not those the rooms of the buckets were counted for. Refused by name.
- **Each display has its own list**, culled by its own planes against spheres. Two eyes have two `CullView`s with one `list`: what either sees is drawn for both.
- **A command for each version among 64 neighbours**, with as many instances. Tried on 2026-12-23, 100 000 boxes of 12 triangles, a fifth seen unless said; ms of
  passes, depth and colour together:

| RTX 4080 / Steam Deck | a command an object | **one a version in 64** | one a version in the view |
|---|---|---|---|
| 500 meshes, slots mesh by mesh | 0.225 / 2.70 | **0.089 / 2.55** | 0.112 / 2.61 |
| 500 meshes, mixed | 0.226 / 2.71 | 0.239 / 2.87 | 0.114 / 2.65 |
| 2 meshes, all 100 000 seen | 1.04 / 11.1 | 0.32 / 9.7 | 0.34 / 9.0 |
| ten objects, the passes alone | 0.014 / 0.022 | 0.019 / 0.035 | 0.048 / 0.091 |

The last is a stable counting sort: best where meshes are mixed, but 11 dispatches instead of 4, most of them again for each view. The gain is 6 to 13 % on the Deck, 2
% at 48 triangles; 2.5 times on the 4080.
- **The order is fixed.** `atomicAdd` saves 0.08–0.17 ms on the Deck, but its order changes every frame, and of two surfaces of equal depth the last wins: flicker, and
  no two runs equal bit for bit. Inside 64 the order is by the first slot of the same chain, seen or not, then version, then slot: so what else is in view never turns a
  pair. An empty command costs the Deck as much as a full one, 56 ns: hence compaction.
- **Nothing overflows**: the CPU knows how many objects a bucket holds, and a list has room for all of them, 64 bytes an object and view with switches. For lamp maps
  that is too much, so they are culled in batches over the same buffers. The CPU records one `drawIndirect` a list and bucket that has members.

**What is behind other things is not drawn**, where `scene.skipsCovered` is on: `prepass` of the displays goes in two parts. A `Scene` begins with it off, an app with it on (`AppSettings.skipsCovered`).

| Step | What |
|---|---|
| `cull_shown` to `commands`, `depth_only` | of the objects in the frustum those that the last frame has shown, their depth, resolved to the farthest sample |
| `pyramid` | the farthest depth of 2×2 pixels, of 4×4, … of 256×256, a pyramid for each eye of each display |
| `cull_uncovered` to `commands`, `depth_kept` | all objects against it: what is not behind is what the display sees; of that, what the first part has not drawn adds its depth |

- **The picture is the same to the last bit**, for three reasons. What is left out is behind the depth in every pixel its sphere may touch, so none of it would be seen. Colour, markings and glass are
  drawn once, after both parts, out of one list, in the order they have without this. What the last frame has shown decides only what is drawn first: after a jump it is wrong and costs time (decision 22).
- **An object is its sphere**, as for the frustum. Its rectangle of pixels is exact, 1/16 of a pixel wider, and read in at most 4×4 texels of one level; its nearest point is compared with the farthest of them.
  One that reaches the near plane is seen. For what floats lose the radius is larger by 2 millionths of the distance. Of the triangles of `street-three` 2×2 texels leave out 44 %, **4×4** 47, 8×8 48, 16×16 49; from 8×8 on the reading costs what it saves.
- **Markings are never left out**: they are drawn nearer than they are, by what their slope says. Mirrors, maps of shadows and rays see all, as before.
- **`DisplayCover`** is what is kept for a set of displays, by its picture and its rectangles: the pyramid, 16 MB at 7680×1440, and a bit an object and list; a picture with samples gets a `resolvedDepth` for it, 44 MB there. Each pane of an editor has its own. The first frame of one
  knows nothing, and draws all in the second part.
- **The lists are twice as many**, 64 bytes an object and display more: the first half is what a display sees, by the other the depth is drawn, in its first part and then in its second.
- **What it gives**, ms of a frame of the GPU, off and on by turns, 4 samples, 2026-12-24:

| | RTX 4080, 1280×800 | RTX 4080, 7680×1440 | Steam Deck, 1280×800 | triangles of the colour, 7680×1440 |
|---|---|---|---|---|
| `street` | 0.99 → 0.81 | 3.01 → 2.54 | 9.68 → 8.28 | 3.31 M → 1.75 M |
| `town`, dense | 1.00 → 0.16 | 3.01 → 1.13 | 7.87 → 2.60 | 15.4 M → 0.02 M |
| `town-air`, from 150 m | | 4.60 → 2.63 | | 19.0 M → 4.3 M |
| `cabin`, nothing hidden | | 6.37 → 6.54 | 6.52 → 6.48 | 0.15 M → 0.15 M |
| `drive`, nothing hidden, 960×600 | 0.43 → 0.47 | | 3.76 → 3.98 | |

With it on, a laptop with a GTX 1650 under Windows 11, 2026-12-26, 1280×800 and `drive` at 960×600: `street` 6.4 ms, `town` 1.1 ms, `drive` 2.3 ms.

- **The price is that of the pixels**, some 0.2 ms at 7680×1440 and 0.03 at 1280×800, 0.2 on the Deck, and 0.02 to 0.06 ms of the CPU; the gain is that of the triangles that are left out, 0.15 ms a million on the RTX 4080 in the town and 0.4 in the wood.
  Below half a million at 7680×1440 it does not pay. The engine does not switch it by itself: settings are the player's (decision 25).
- Off it costs nothing: no pass, no memory. With several samples it needs `DepthResolveMinMax`; where that is not, on llvmpipe, `scene.canSkipCovered(picture)` is false and all is drawn.
- `counts` tell how many objects and triangles are behind other things, as the last frame has found it, F1 and F2 too.
- Tried: resolving the depth by a pass of its own takes 0.12 ms at 7680×1440 instead of 0.07 at the end of the first part; `textureGather` for the first level is no faster, and
  leaving that level unwritten saves 0.004 ms of 0.08.

**LOD.** A `LodRule[P]` is a GLSL function `float version(LodObject object, P own)` and `write(list)`, which gives its parameters for this list, as an `Environment`
does: 2.25 is version 2 with a quarter of its samples already given to version 3, and what is past the last version is the last one. It gets the distance from the
viewpoint to the sphere, its radius, the errors in metres and `pixelAngle`. The scene takes a rule and has no default;
`LodByError(pixels, band = 0.01)` is the helper, passed by `prostor-engine`: the last version whose error is under so many pixels of the finest display. `fixVersion`
overrides it for a node. `pixelAngle` is that of the axis; at the edge of a wide display a pixel is finer, and an error shows a little more.
- What is blended takes one version at once, a marking the finest: `versions` knows the coverage of each bucket.
- `chosen` is written before any culling, for all objects, those behind too; displays, and later shadows, mirrors and rays, read it and never choose. A pure function of
  distance, and with rays of what is ready (section 3): no timer. A target of one sample takes the version with the larger share; a ray that starts on one side of a switch meets that side (section 5).
- The distance is to the sphere, not the box: never farther than the truth, so never too coarse, and less to read. A long runway is drawn too fine: cut it into parts.
- **Versions made by hand** with vertices of their own are one mesh, `Mesh.ofVersions`; the import keeps them. They share one ball and so switch together, and one material.
- **Hiding a switch.** Versions share the samples of a pixel: the finer keeps the first n, the coarser takes the rest. A bucket gets a second list, "switching", with
  two commands for each version, drawn after the plain one by variants whose shader writes `gl_SampleMask`, on every path; in colour with `early_fragment_tests`. What
  does not switch is drawn as if there were no switches. `cull` rounds the eighths to whole samples, so what is under half a sample is plain; the samples are those of
  the picture, one number for a `SceneDraws`, for by views the order inside 64 would have to be found again for each list. The mask is needed in both passes. Where
  two objects have surfaces of equal depth, the one in the middle of a switch wins, for it is drawn later: such a pair may turn when one enters the band.
- **Samples and the rule may change from frame to frame**: `prepass` takes the samples from its picture, once `prepare` has met them; `pixels` and `band` of `LodByError`
  are variables that `select` reads anew.
- **Softly or at once is the choice of the game**: `band = 0` switches at once and leaves the lists of switching empty. Softly suits crowns of trees
  and a slow eye with 2 samples or more; at once suits what hardly shows a switch, rocks for one, a look that wants no mixture, and one sample a pixel, where it is so anyway.
  It is for the look, not for the time: against 1 % it saves 0.02 to 0.06 ms of the Deck by the table below, against 10 % 0.2 to 0.4.
- **One object softly, another at once** is a rule of your own: it sees the distance, the radius and the errors of each object, and the `detail` of its node.
- **One node otherwise than the rest**: `scene.lod(node, NodeLod(detail, begin, end, band, distances, childrenAreVersions))`, for all below it too. Of the nodes above a thing the nearest that has one holds, whole.
  - The numbers of a node are an `ObjectLod`, said once and not in each frame; `detail` is `object.detail` of the rule too, a setting of the player for `distances`, not for `begin` and `end`.
  - **What ends** goes by samples of a pixel, as a version does: a function of the place alone, so a replay is the same. At once with one sample a pixel and under glass. While it goes it shows one version, the nearer one of a switch.
    A thing past its end still has its slot and is looked at by `versions` and `cull`. **What begins** takes the last samples, as the coarser of two versions does, by the second list of its bucket: its first command there draws nothing.
  - **`distances`**: whatever the display says, so a wider one shows no finer version. The last `band` before each is the switch, before the distance and not around it.
  - **Nodes that are versions**, `childrenAreVersions`: made by an author, with other meshes and materials. Each child has a `LodRange`, from its distance to that of the next one. Three things are one for all of them, so the samples of two add up to a pixel at every
    distance, to the last bit: the ball, a **`VersionsBall`** around all versions in a slot of `ObjectBounds` with an empty chain, which moves as objects do and is fitted anew when something below the node moves in it, comes or goes; the numbers, `goes` and `end` of
    one being `comes` and `begin` of the next by one formula of the CPU; and the line of the shader that makes eighths of them. The last child stays, so a hole is not to be had by any numbers, by a version that was removed or by one that is not there yet.
    What a node below a version says holds within its range and by the same ball. Versions of versions are refused: one distance chooses.
  - Rejected: **`begin` and `end` alone.** Near and far of one thing have balls of their own: centres 3 m apart and radii that differ by metres are a hole or both at once over as many metres, and in a band samples that belong to nobody. `begin` is still there, for a far thing that has no partner, as
    terrain that is cut in other pieces. Rejected: a list of nodes in place of a parent: a file or a tree of a model can say a parent, it moves as one, and what comes later is known to belong to it. Rejected: the ball of the finest version for all: it is no ball around the others, and goes with it.
  - **What an author's numbers mean.** Theirs overlap by some metres, for each is measured to a centre of its own, and in the overlap both are drawn. Here the larger of the two numbers is the one change: the finer stays as long as either allows, and the `band` before it is the overlap.
  - **Maps of shadows** are not told when a thing changes over, as they are not for versions of a mesh. What they have kept is of one of the versions, never of none and never of both; the next level of the sun or the next size of a lamp's map brings the other.
  - Rejected: distances in the mesh in place of errors, marked by the sign: a chain and a prepared file of another kind, for what a node says as well. And the numbers in the chain of versions, a chain for each node that has some: nothing to read for an object, but all that finds a mesh by the number of a version would have to know them.

The ways to hide it, 2026-12-23, 1280×800, MSAA 4, 10 000 rocks with 7015 in view and 2500 trees of cut-out leaves with 3541, depth and colour in ms
(`SwitchBenchmark`). B is a pipeline and a list for each mask, C a hard switch:

| Steam Deck / RTX 4080, in the band | A, the shader | B | C |
|---|---|---|---|
| rocks, 0 % | 3.64 / 0.18 | 3.64 / 0.18 | 3.64 / 0.18 |
| rocks, 1 % | 3.71 / 0.17 | 3.69 / 0.17 | 3.65 / 0.17 |
| rocks, 10 % | 4.07 / 0.19 | 4.01 / 0.19 | 3.69 / 0.17 |
| rocks, 100 % | 7.77 / 0.39 | 7.41 / 0.39 | 4.17 / 0.21 |
| trees, 1 % | 3.64 / 0.17 | 3.65 / 0.17 | 3.62 / 0.17 |
| trees, 10 % | 3.81 / 0.18 | 3.79 / 0.18 | 3.60 / 0.17 |
| trees, 100 % | 6.13 / 0.37 | 7.42 / 0.38 | 2.54 / 0.16 |

**A stays**: B is 0.06 ms faster at 10 %, its longer culling not counted, and needs six lists a bucket. What it looks like (`SwitchFlight`): an eye stands still while
the error it allows grows as on a walk away, so only switches change pixels; 700 rocks, 350 trees, 1280×720, changes between frames in 1/255 of what is shown:

| | 6 m/s, 50 m away: the greatest | pixels a frame over 32 | over 64 | 30 m/s: the greatest | over 32 | over 64 |
|---|---|---|---|---|---|---|
| C, hard | 144 | 250 | 78 | 144 | 1759 | 714 |
| A, a band of 1 % | 68 | 30 | 0.1 | 144 | 1471 | 336 |
| A, 2 % | 68 | 30 | 0.1 | 100 | 1083 | 42 |
| A, 5 % | 68 | 30 | 0.1 | 72 | 272 | 1.0 |
| one sample, `pixels` = 1 | 144 | 272 | 109 | 146 | 1834 | 855 |
| one sample, `pixels` = 0.5 | 141 | 57 | 21 | 144 | 1280 | 576 |
| one sample, `pixels` = 0.25 | 140 | 12 | 5 | 144 | 763 | 333 |

- **The band is wide enough when it takes four frames to pass**, then no step is over a quarter: 1 % at a walk 50 m away, 5 % at 30 m/s. As versions follow each other
  at twice the distance, 5 % has some 7 % of the objects in it: by the table above up to 0.3 ms of the Deck.
- **One sample a pixel switches hard**, as C does: a rock hardly shows it, the crown of a tree changes as a whole in one frame. What would hide it is a pattern of the
  screen or a blend over frames, which is noise or a trail in motion (decision 22), or both versions blended, which needs an order and a depth of each. A smaller `pixels` makes switches rarer and
  smaller: at a walk 0.5 leaves a fifth of the pixels that change by over 32, 0.25 a twentieth, for a fifth to two thirds more time on the RTX 4080.

### Pieces of a mesh
`docs/meshlets.md` has the rules. A `Scene` made with `hasMeshlets` keeps the pieces of cut meshes, and while `cullsMeshlets` is on each is drawn or left out by itself. Without the option there is no buffer and no pass, and every shader is letter for letter that of an engine without pieces: `commands` has a text of its own
for the gaps, put together from the same parts, for one text with functions that answer "whole" took up to half as long again. `MeshletsSuite` looks at all that is compiled.
- **Where they lie**: the `MeshletStream` as it is among the words of the pool, behind the indices of its mesh. So what goes, comes back, is refused or is replaced by other levels takes its pieces along, and `SceneLimits` need no share for them.
  `VersionMeshlets`, 8 bytes beside each `LodVersion`, says where those of a version begin and how many they are.
- **Who goes by pieces**, `MeshletBuckets`: plain opaque things and cut-outs whose type moves no vertices, not in the middle of a switch, of a version with `leastMeshlets` of `Scene` at least. A mesh whose versions all have fewer counts for nothing: it takes no share of the room, and a scene of such alone has no pass of pieces. A live mesh and one with bones have none.
- Pieces go through the passes by **batches** of 64 of one object, a group of a shader each. After `cull`, which is as ever, and whose counts of commands are made anew:

| Pass | Runs over | What |
|---|---|---|
| `meshlets/count` | 64 objects | how many batches the seen ones among them want, for each bucket |
| `meshlets/starts` | a bucket | `starts` once more: where the batches of each 64 objects begin |
| `meshlets/batches` | 64 objects | a `MeshletBatch` each; who finds no room is drawn whole; the commands of the others are counted |
| `meshlets/cull` | a batch | each piece by the planes, the cone and the pyramid, for all lists: a bit each; the number of runs is added to the commands of the 64 objects |
| `starts` | rows and lists | as ever, and where the runs of each batch begin |
| `commands`, another text of it | 64 objects × list | as ever, with a gap for the runs of each object that goes by pieces |
| `meshlets/commands` | a batch | a `DrawIndexed` for each run |

- **A run** is pieces that follow one another and are all seen: their indices do too, so one command draws them.
- **The order is that of whole objects**, to the last triangle: the runs of an object lie in the row where its command would. Tried on paper: rows of their own for pieces, simpler by the gaps; but then of two surfaces of equal depth the other one wins as
  soon as one of them goes by pieces, and the picture is not the same.
- **The picture is the same to the last bit** for the reasons of `skipsCovered`. In its first part the depth gets the pieces in view and not turned away of what the last frame has shown; in the second the colour gets those that are not behind it, and the depth those
  of the same pieces whose object the first part has not drawn. So each piece of a colour list has laid its depth, and no history of pieces is kept.
- **Turned away** by the cone of `docs/meshlets.md` and an angle more, for the picture to be the same to the last bit: corners are moved to a grid of 1/256 of a pixel, and that may turn over a triangle which is seen from behind and nearly edge-on. It does so only to one narrower on
  the picture than two such moves, 3 steps with what floats lose; seen `d` beyond edge-on it is `sin d` of its least height wide there. So the piece goes if the angle is at least `3 steps / (least height in pixels)`, and `MeshletStream.narrowest` has that height, 0 for a piece
  that nobody has measured: no cone then. A piece that a plane near or far cuts has no cone either, for the cut makes corners. Without this an open sheet of needles, seen from behind at up to 0.05 beyond edge-on, had 1 to 90 pixels of 240 000 wrong; with it none, `MeshletsSuite`.
  Rejected: a fixed margin, which no needle respects. llvmpipe is not held to it: there such a triangle turns over or not by what else is in its draw, and triangles 14 pixels out of view change it.
- **What floats lose** of a place far from the origin of the frame or of its mesh, 1e-6 of both ways, is added to the ball and to the angle.
- **The room** is `meshlets` of `SceneSizes` or `SceneLimits`, parted among the buckets by what all their objects want at most: a bucket that wants less than an even share gets all. In a bucket objects are served in the order of their slots, and all after the
  first that finds no room are drawn whole. It is a function of what is seen, so two runs are equal.
- **All goes whole where the room for runs would take the count of draws away**: without `drawIndirectCount`, or with `maxDrawIndirectCount` under the length of `commands`, each list would clear them all and draw them all.
- A dispatch over batches is as long as the room or as what all objects want, whichever is less: `VulkanComputeCommands` has no indirect one, and a group without a batch ends at once.
- `count` tells how many pieces and triangles are left out, by a buffer that only a question has.
- **What it costs**: with `skipsCovered` 0.11 ms a frame on the GTX 1650, of any scene in which something of `leastMeshlets` stands, in view or not. Some 0.08 of it are the passes as long as the room, `meshlets/cull` twice, `meshlets/commands` and the longer `starts`: a dispatch as long as what is found would save a part.
- **`leastMeshlets` is 16**: rocks of 1 to 28 pieces lose by it on the GTX 1650, of 1 to 13 on the Steam Deck. In a wood of versions 16 has a tenth of the commands of 2, and nearly all of its gain.
- **Runs, not a command a piece**: on the GTX 1650 the same time within 1 %, with half the room for commands.
- **A trap of measuring**: the first frame with `skipsCovered` knows nothing, and the second lays the depth of all, so `MeshletsBenchmark` counts the fourth. Taken from the second, whole things looked four times as slow as pieces.

## 5. Drawing
- **Bucket** = material type × opaque, cut-out or a layer of markings × one or two sides × indices of 16 or 32 bits. The standard type has at most 8 and 4 for each layer, each own type as many; a usual scene
  uses 3 to 6. Indices keep two widths: widening would add some 24 bytes a vertex to its 28. One call draws all materials of a bucket.
- **Prepass always**, in `depthOnly`: opaque first, then cut-outs. Colour, in `colorOverDepth`, tests `EQUAL` (no hole in 2.09 million samples on both cards), writes no
  depth, and needs no alpha test. `invariant gl_Position` and one GLSL function `scenePosition` in all passes (the place where far ground will bend down, decision 16). In a car simulator
  the prepass lost 0.16 ms on one QHD screen and won 0.45 on three; it also carries coverage and Hi-Z.
- The mask is written in colour too: versions share vertices, so a triangle kept by both has equal depth in both.
- **Cut-outs under MSAA**: alpha is sharpened to one pixel, `(a − threshold) / fwidth(a) + 0.5`, and the shader itself covers that share of the samples its version
  owns, in a fixed order: no dither of the driver. The rounding goes on from one version to the other, so two that cover alike take together what one alone would, and a
  switch does not tear leaves. With one sample the same rounding is a plain test. A disc of 0.385 of its picture
  covers 0.344 to 0.397 where the picture is 64 pixels to 1.7: mips of cut-outs end at 8 texels, for in smaller ones it vanished (`import/DESIGN.md`).
- The background is a triangle at depth 0 after the opaque: `skyBehind`.
- **Blended** objects, few, are sorted on the CPU, once for each eye, by the distance from it (the middle of two) to the centre, a radius and not a depth: so monitors
  with one eye have one order and agree at the seam. `select` keeps their centres in `seen`, `prepass` sorts, for a mirror from its own eye. A pass of theirs writes one
  command each in that order, empty if culled; a run of equal pipelines is one call. They switch LOD hard. A scene without them has no such pass.
- **Markings** (`MaterialState.Marking(layer)`): road markings, tracks of tyres, patches, decals. Drawn in the pass of colour after the background, from the lowest layer to
  the highest, by the commands of the culler and so without sorting; blended; they write no depth. They are tested with a bias of depth of **2 pixels of their slope** and 16
  steps: a marking wins over what lies as near behind it as its own plane, moved 2 pixels across the picture. By that a wheel on it is covered at its foot for 2 pixels at most,
  whatever the distance and the angle. Of one layer the order is fixed but not promised. A marking has always its **finest version**: a coarser one spans hollows and sinks into
  hills. Under glass; on a pane take `Blended`, which writes no depth
  either: dust on the inner side of a windscreen has its centre nearer to the driver, and so is drawn after the pane.
  A layer over the whole of 1280×800, MSAA 4: 23 µs on the RTX 4080, 1.0 ms on the Steam Deck.
- **Sorting is of whole objects**: panes of one car are meshes of their own; glass inside glass of one mesh may be wrong.
- **A window is one sheet, `doubleSided`, with its front outwards.** Its back mirrors no sky, else a grey veil lies over the windscreen before the driver: nothing tells
  a pane of the roof above it. Nor does the far window of a room, seen from the street through the near one. A pane with a thickness has two fronts and
  mirrors the sky on both sides; one that has a thickness and is `doubleSided` darkens twice.

The ways to lay a marking on the ground, 2026-12-23 (`MarkingBenchmark`): asphalt of hills up to 0.9 m, a vertex each 2 m, its versions by 1 pixel of error; lines of 0.3 m each 12 m and
squares, with vertices of their own; an eye 1.2 m above it, three displays of 2560×1440, MSAA 4. Markings have their finest version but for the last row. In percent, by the distance in metres: what of the markings is
not seen though it lies open, that is no farther than 1.15 of the way to the ground of its pixel; what of that comes and goes in a step of 0.4 m; pixels of things before
them that show a marking:

| | lost, 1 cm above: to 100 | to 300 | to 500 | lost, in the plane: to 100 | to 300 | to 500 | flickers, 1 cm: to 300 | to 500 | through things |
|---|---|---|---|---|---|---|---|---|---|
| nothing | 0.7 | 7.6 | 18 | 48 | 42 | 32 | 5.7 | 15 | 0.15 |
| moved along the ray by 0.001 of the way | 0.2 | 4.2 | 14 | 9.3 | 15 | 18 | 3.5 | 12 | 0.17 |
| by 0.01 | 0.1 | 2.6 | 12 | 0.3 | 2.8 | 13 | 2.4 | 11 | 0.32 |
| by 0.05 | 0.1 | 2.4 | 10 | 0.1 | 2.4 | 10 | 2.2 | 9 | 1.15 |
| a bias of 1 pixel | 0.1 | 2.4 | 11 | 0.1 | 2.4 | 11 | 2.2 | 10 | 0.19 |
| **2 pixels** | 0.1 | 2.1 | 9 | 0.1 | 2.0 | 10 | 2.0 | 9 | 0.23 |
| 3 pixels | 0.0 | 1.9 | 9 | 0.1 | 1.8 | 9 | 1.8 | 8 | 0.27 |
| 2 pixels, markings with versions of their own | 0.6 | 13 | 36 | 0.8 | 13 | 46 | 8.1 | 23 | 0.23 |

- A shift along the ray keeps as much as the bias only from 0.05 of the way, and then five times as many pixels of things show a marking behind them.
- What is lost still beyond 100 m is not of the versions: with the finest ground it is 2.0 and 9.0. Some of it may lie behind a crest, for the measure takes 1.15 as open; not looked into.
- As opaque things in the prepass with the same bias they look the same, but their biased depth stays for those after them, a layer cannot lie on a layer, and no edge is soft.

### The opening for light
How lamps and shadows get to surfaces is not the business of a scene, as a sky is not: `prostor-light` does it, or a program by itself. Without either there is `PlainLighting`, the lights of the
environment alone; the picture is the same bit for bit as before there was an opening.

- **`SceneLighting`** is GLSL the shaders are compiled with, `sunShare` and `lampLight`; `lit` calls them, so what is opaque, cut out, a marking or glass is lit alike: paint is in the shadow that lies on its road. **`FrameLight`** is what it has made for one
  list, an address and the reads to declare: `opaque(list, draws, light)`, `blended(list, draws, light)`. It names its `lighting`, and a scene refuses the light of another one than its own, for its shaders would read garbage.
- They get the normal of the triangle beside the place: a shadow map is compared along the triangle, and an interpolated normal is another one. `sunShare` takes 0 for a place in the air.
- **Still and moving**: an object is in views of `ViewKind.StillShadow` or in those of `MovingShadow`; `Shadow` is both. It moves from the first change of its pose, or of its live vertices, until `framesToRest`
  frames without one, 60: a rest and a start each cost a piece of the maps of what is still, and a thing that stops for a moment should not pay both. Frames are counted by lists, so three viewpoints in one do not hurry it.
  **What sways by its shader never calls `move`: it always moves**, unless its `VertexMovement` says `movesShadow = false`, for a forest would be drawn anew in each frame; its shadow is then as it was when last drawn.
- **What has changed**: `val casters = scene.trackCasters()`; after each `select`, `casters.take(list)`, and `casters.still` has the balls in which what stands still is another now, `casters.moving` where each moving thing was and is; `nextMoving` goes over all that move, those too that wait for `framesToRest`, and `balls` says where they are.
  `add`, `remove`, `show`, `seenIn`, `fixVersion`, live vertices, a material that changes the holes of a cut-out, its sides or its type are told; a `move` to the same place is none, for the pictures too. Not told: parameters of a type of
  one's own. What a list that is given up was told is told again; over 65 536 changes, and at first, it is `everything`. Any number may ask, each hears all; **while nobody does it costs nothing**.
- **`lens(node, lamp)`**: `lensGlow` of the lighting, asked by the vertex shader of the colour passes, takes the place of the emission of the material; a texture of it and `emit` stay factors. A lens casts no shadow, for a lamp shines from inside it.
  `SeenArea` is how large it is, for who draws it as a point far away. The depth passes are compiled without the lighting: they are drawn before there is a light to read.
- **`groupOf(node)`** is what a map of shadows is told to leave out: this node and all below it cast no shadow in it. The displays leave nothing out.
- **`bindCasters`** binds all that draws the depth of one bucket into a map, `drawIndirect` by commands of one's own follows; `prepare` of formats without colours makes its pipelines: what is nearer than the map begins is pressed onto it (`depthClamp`), and still casts. Buckets of glass and
  of markings, those whose `coverage` is not `isSolid`, are refused there: glass casts no shadow, and a marking lies on what does.
- **`ShadowCuller`** finds what each map sees and draws it by `bindCasters`; `begin`, `add` a map for each owner, `cull`, `draw`. It is here and not in `prostor-light`, for it reads the lists, groups and versions of the scene and nothing of a lamp: so a module with other maps has it too.

### Mirrors
`ProstorApp` draws what they show. By hand it is one call between `select` and `prepass`, which borrows the picture of the displays before they need it:

```scala
val seen = scene.select(list, viewpoint)
scene.mirrors.draw(list, seen, picture) { draws => ownPass(list, draws) }   // far lamps, lines: your passes, into each mirror
val draws = scene.prepass(list, seen, picture)
```

- **The glass is an ordinary metal**: `baseColor` is its tint, and darker at night by `scene.change`; `metallic` is how clean it is, the rest is lit as dust; a normal map bends the reflection. Where there is
  no picture it reflects the sky as any metal: in another mirror, under 4 pixels of it seen or as small as `fade` says, for a headset, in a pass of one's own that has not called `draw`.
- **One picture serves all displays**, for they have one eye: over a seam, and over a bezel, whose hidden strip is drawn too. It covers only the part of the glass that some display shows, and has the pixels
  that part takes where they are finest, times `mirrors.scale`. A glass nobody sees costs a test on the CPU.
- **A picture or rays**: where a selection has `reflections`, `scene.mirrors.choice` says which glass has a picture. By default, `MirrorsByPixels`, those of 140 000 pixels on the displays and more, and one that has a picture keeps it down to
  93 000; the others are shown by rays, which are cheaper for so few (`raytracing/DESIGN.md`, 5). `MirrorsByCamera`, `MirrorsByRays` or one of your own; without rays it is not asked, and `scene.mirrors.fade` alone says what is too small.
- **`longestSide`**, of the picture in pixels, is a second limit beside `scale`: the lower one of both counts for each glass, so on wide displays the large one of the cabin gives up pixels and those of the doors do not. The image of all pictures only grows:
  a lower limit leaves it as it is, a higher one makes it anew once. With 1024 on three displays at 7680×1440 the passes of the three mirrors take 0.5 ms for 0.8 on the RTX 4080, by night, and the picture of the cabin mirror alone is softer.
- **`fade`, where no rays can stand in**: a glass of few pixels has a camera, a culling and draws of its own as a large one has. By `MirrorFade(gone, whole)` the picture gives way to the sky, as light and by the size, so nothing pops and nothing needs to remember what it was.
  - **The size** is that of the longer side of the whole glass where a display shows it finest, though the picture is of what is seen alone: by that a glass that leaves the display would fade. Over a bezel, in a turn of 0.3° a frame, the share goes on by steps
    under 0.01 of a band of 100 pixels.
  - **What is left to the sky** is metal of so much less colour, 1 - share, which mixes two lights by one evaluation of the surface. What any smooth metal reflects at a grazing angle has no colour, so it is taken from the light of the sky, or at 74° from
    the normal the picture would begin to give way by a step of 28 % of the difference; it is 3 % now, and no more at any lesser angle.
  - **Dust under full sun** still makes a step there, for a picture shows it dull and the metal that is left is smooth: seen from the front 3 % of the light of the glass with 5 % of dust, 7 % with 10,
    22 % with 30; at 74° and 5 % of dust 14 % of the difference to the sky. Rejected: a glass that grows rough as the dust takes over, its steps are
    0.33 to 0.36 of the difference in place of 0.30, for a metal half as rough spreads the sun over itself; dust left to the base, 0.54 at the place where it begins.
  - **Price**, RTX 4080, 7680×1440, nine cars before one, each with three mirrors, no rays: the pass `mirrors` takes 1.04 ms, 0.65 from 32 down to 16 pixels, 8 % of the frame, and 0.48 with a `longestSide` of 1024 too. The some 20 pictures that fall away have cost some 20 µs each, for few pixels save no triangles; so a glass
    that is giving way costs what it did, down to the last.
  - One that has no picture is still turned and bent as it is said, by the list of the shader.
- **How it is bent**: `MirrorMaterial(m)` as the normals of the mesh say, along any axes; `MirrorMaterial(m, radius = 1.2)` like a ball of so many metres, whatever the normals are;
  `MirrorMaterial(m, radiusAcross = 1.2, radiusUp = 2.4)` by two radii, `MirrorMaterial.flat` for a side that is not bent. The axes are the sides of the least rectangle around the glass; the width is that nearer to the
  horizontal of the mesh, whose y is up. No uv is asked. A player's zoom is other radii while it runs: `scene.change(own, own.value.copy(radiusUp = 0.9f))` for
  `own = cabin.parameters("door mirror", scene.mirrors.materialType)`.
- **The image of the eye** is where the camera stands, the glass is its near plane: what is behind a mirror does not come into it. A bent glass has no single image, and by two radii two lines in its place: the camera
  stands between them, at the mean of both distances by the sides of the glass, and the pixel follows its own exact ray to 8 m and asks the picture there. What is nearer or farther stands a little beside, all of it together, without a
  seam. The most, in a corner, by calculation, for a door mirror of 18×12 cm, the eye at 0.75 m, in pixels of 0.4 mrad (`SceneMirrorsSuite` finds less, at 0.8 of the way to the corners):

  | radii, m | at 1.5 m | 3 m | 30 m | the horizon |
  |---|---|---|---|---|
  | flat | 0 | 0 | 0 | 0 |
  | 1.2, a ball | 8 | 3.4 | 1.7 | 2.3 |
  | 1.2 and 2.4 | 14 | 6 | 3 | 4.2 |
  | 1.2 and flat | 27 | 12 | 6 | 9 |
- **Aimed elsewhere than the mesh looks**, `scene.mirrors.turn`, a `MirrorAim` of a node: the glass of a housing has no room to turn. It shows what the turned glass would, seen through the place of the mesh: the pixel goes on along the ray
  of the eye to the turned glass and is reflected there, with the bend of the mesh turned too. So of a flat one there is one image of the eye again, and the picture is that of the turned mesh, not beside it by up to 9 cm for 20° in a cabin.
  Lamps at 3 to 100 m stand in a flat one aimed by 8° and 20° within 0.14 pixels of 0.43 mrad of their place, in a bent one as well as if it were not aimed.
  - **Its picture begins** at a plane parallel to the turned one, before the foremost corner of the mesh and `clearance`: for 20° and a half of 13 cm, 4.4 and 3 cm. A half of the glass lies before the turned plane, and what is between the two and around it, the
    housing, is not to be seen. Rays begin there too. Cut by the plane of the mesh instead, the rim stays, which stands before it. From an eye nearer to the turned plane than that the glass shows the sky, or what rays bring.
  - **A turn by nothing** is for the clearance alone. A glass of 19×12.5 cm, 0.7 m from the eye, in a bowl whose rim stands 1.5 cm before it: with 3 cm no pixel differs from a scene without the bowl, flat or of 1.2 m, by a camera or by rays. With none there
    is the rim, a line of 1 to 2 pixels at its foot, the millimetre at which a picture begins, and in the convex one by a camera a strip of 40 pixels of the road, for the image of the rim stands aside of it.
    **A rim higher than the clearance** stays in part and has a gap under it, by rays too: that is what cutting it is. Without a rim the picture is the same to the bit as without a turn.
    It costs nothing: said of three mirrors in each frame at 7680×1440 the pass takes 0.77 ms and 0.80 without, for what stands within the clearance is not drawn; a frame allocates no more.
  - By a node and not in `MirrorParameters`: equal materials of a model are one, and the left mirror would turn with the right. A glass without a picture, by rays, small or in another mirror, is in the list of the shader for its turn alone. What a ray meets on its way
    is still reflected as its mesh looks.
- **Radii that are not of the mesh**, by numbers of the material or changed as the program runs, are told to rays by the same list, as a turn by nothing: what a ray has of its own is the normals of the mesh, and it showed a flat glass, 26 % of its pixels
  not those of the camera. The picture by a camera stays, within 1 of 255. In another mirror or beyond the 32 of the list a glass is still as its mesh.
- **Hollow ones are refused by name**: the same way errs by 15 pixels for a radius of 3 m, whose focus is twice as far as the eye, and by hundreds near the focus.
- **Versions are those of the displays.** The way by the mirror is never shorter than the straight one, so they are never too coarse. Culling is one for all mirrors. Glass and films are sorted from the image of the eye.
- **What is in it**: all of the scene, markings and glass too, as the displays draw it. What a program draws itself, far lamps, `Lines` of a debugger, is there only if its pass is given to `draw`, with
  `viewpoint.copy(groups = draws.groups)`: gizmos are for the display. Smoke is of the air and is there by itself.
- **Every frame.** By calculation a picture one frame old, at 200 km/h and 120 Hz, is wrong in the cabin mirror by 28 pixels for the road 10 m behind and by 3 at 30 m, and by 5 when the car shakes by 0.2° at 10 Hz; at 60 Hz twice that.
- **Glare** of a headlight in a mirror comes with that of the display. The air of its picture begins at the glass, `Camera.begins`: that between eye and glass comes with the display.

- **`mirrors.level`, a mirror that lies and has no edge** (`LevelMirror`, for water): a glass whose image looks along its normal would need a window of nearly 180° at a grazing angle, so here the camera itself is turned over, eye, axis and up, and right and left change places.
  A pixel of the display and one of the picture then look at the same spot of the level, and the shader goes from there by what is known of the place: the depth says how far the thing is, and a wave bends the way by that. It is drawn at half of the display each way, with the mips of the picture for
  slopes finer than a pixel, stretched upwards as light on water is.
  - **Its sky is left out**, by a share in alpha: a rough surface has a better one, and the sun glints where nothing stands before it.
  - **What lies under the level is seen by that camera**, for its near plane is not the level: the bottom at a shore, a sunken rock. A pass takes it out and puts there the nearest thing that is over the level, up from it. An oblique near plane would be exact, at the price of a third kind of depth in `placeAt`, `PyramidView` and the culling.
  - 0.25 ms on the RTX 4080 at 1280×720, an island with a wood; rays took 0.63 there and saw no ground, for a shader moves it (`nature/DESIGN.md`, 9).

What the pass `mirrors` takes, milliseconds of the GPU, 2026-12-23. The one display sees the left mirror and a part of that in the cabin, the three see all:

| | the frame without | `scale` 0.5 | 1 | 1.25, the default |
|---|---|---|---|---|
| Deck, 1280×800, street of houses | 4.85 | 0.30 | 0.53 | 0.69 |
| Deck, a road through a wood, 10 000 objects | 6.39 | 0.71 | 0.97 | 1.12 |
| RTX 4080, 7680×1440, houses | 2.37 | 0.16 | 0.29 | 0.37 |
| RTX 4080, 7680×1440, wood | 3.0 | 0.24 | 0.36 | 0.44 |

By pixels, to choose between this and rays: the pass `mirrors` on the RTX 4080, ms, three displays of 2560×1440, MSAA 4, by day without shadows and lamps, 2026-12-23. The pixels are those of the pictures, `scene.mirrors.views`,
`width * height`: with `scale` squared of what the glasses take on the displays.

| | left mirror, 0.39 Mpx | left, 1.54 | three, 0.23 | three, 0.92 | three, 1.43 | three, 3.67 |
|---|---|---|---|---|---|---|
| houses | 0.11 | 0.25 | 0.15 | 0.26 | 0.35 | 0.59 |
| wood | 0.16 | 0.32 | 0.24 | 0.36 | 0.44 | 0.70 |

So 0.11 to 0.18 ms a million pixels, and without any 0.07 to 0.11 for one mirror and 0.11 to 0.20 for three: triangles, which few pixels do not save. The culling is 0.015 of it for one or three.

By night, lit by the lanterns of the street and the lamps of two cars (`mirrors-night` of `bench`), 1.34 of 9.7 on the Deck and 0.16 of 0.63 on the RTX 4080, at 1.25 and 1280×800.
The defaults are for a desktop card. A weaker device takes less `mirrors.scale`, or `mirrors.isOn = false`: each glass shows the sky then and no pass is left but a copy of some 200 bytes.
Over a slanted flat glass edges keep 0.95 of the contrast of a drawing without a mirror at a `scale` of 1.25, 0.88 at 1, 0.98 at 1.4. Memory: one image without samples, about the pixels of the glasses, 8 bytes each.
A warm frame allocates 3 to 4 KB a mirror: its `MirrorView`, `Camera`, `ViewGroup`, `GpuView` and `CullView`, which are values and are made anew, and vectors that the JIT leaves.

Tried or weighed, and left:
- Into the display itself through a stencil: no bent glass, no `scale`, a pass for each display and mirror.
- A picture of its own with samples: 34 MB by calculation where the borrowed one costs nothing.
- Mirrors by turns: they would save the 4080 some 0.25 ms of a frame of 8.3, and err as above.
- An end of sight at 60 m: 0.72 ms of the Deck's 0.97 where half the pixels take 0.71, and things would appear.
- A bicubic filter: edges 0.98 at a scale of 1, but no nearer to the truth (0.0061 of error, 0.0058 without), and it goes below zero beside a lamp.
- The depth of the picture, to ask a convex one where the thing is and not at 8 m: by calculation one or two steps leave the strip at a rim open, for the road that is met there is an answer too, and the horizon breaks beside it; 24 steps from the nearest on nearly close it.
- Leaving out the strip behind a bezel: 2 cm of 60 are at most a fifth of one glass, some 0.01 ms by estimate, for one more picture.
- Not built: mirrors in mirrors and in a headset, which show the sky; a blurred picture, whatever the `roughness`.

### The opening for reflections
What a polished surface mirrors is the sky, `SkyReflections`, on every device. `Scene(…, reflections = RayReflections)` of `prostor-raytracing` gives what is marked the world; a module of another kind may do so too.

- **`SceneReflections`** is GLSL again, `mirroredLight`: the light that comes along the mirrored ray, asked by `lit` for all that is lit. It may light what it meets by the functions a pixel is lit by, `surfaceReflector` and `surfaceLight`, so nothing is lit twice in two ways.
- **Only a type that `isTraced` has it**, by a second set of pipelines for colour, markings and glass; depth is common to both. `MirrorMaterial` is traced, for glasses without a picture, the `types` of the reflections are, and `MaterialType(…, isTraced = true)`.
- **The back of a pane mirrors nothing**, for behind it is a cabin or a room: of what is traced, blended and of two sides the backs go by the first set, then the fronts by the second, two calls for each thing. A shader that could trace costs time there though it does not.
- **By list**: `SceneSelection.reflections`, an address that the module sets after `select`. Where it is 0 the first set draws. `Scene(…, mirroring)` says which of both sets is made from the start, `World` by default, both with `Beforehand`; `scene.prepare(mirroring)` makes the other, or the first list that needs it.
- **`shownSide`** of the piece `shown_side`: whether the fragment is of a thing in one version, or of the finer or the coarser of two that share the pixel. A ray has to leave the surface it starts on, and the other version may lie before it.
- **What such a module may stand on**, and what is changed only with a word to it; the rest of `scene.gpu` and `scene.cull` may change with any commit:
  - *Of the scene*, `scene.geometry`: `meshOf(version)`, and `changes`, while which stays each number means the same mesh. Of a `PooledMesh`: `firstVersion`, `firstLod`, `lodOf(version)`, `chainOf(version)`, `lod(version)` for how
    versions are numbered; `firstVertex`, `vertexCount`, `firstIndex` for where it lies; `mayChange` and `vertexChanges` for when a structure of it is old.
  - *Of a selection*: `isOf(list)`, `viewpoint`, `objectCount`, `bucket`, `bucketCount`, `chosen`, `reflections`, and `buffers`: `places`, `bounds`, `positions`, `indices`, `versions`.
  - *Of `push` in the piece*, a `ScenePush`: `views`, `places`, `extras`, `positions`, `surfaces`, `colors`, `materials`, `sky`, `light`, `reflections`. `drawn` and `own` are of the thing that is drawn, not of what a ray meets.
- A `Surface` that is `polished` shows the sun and the lamps themselves where the reflections `seesLights`, and gives them no highlights: with both a lamp is there twice. `MirrorMaterial` alone says it.

## 6. Materials
The standard one is that of `prostor-model`: GGX, the sun and the sky of the `Environment`, occlusion maps of the model on the sky's part only. Shadows and lamps: section 5.
Features are branches on `flags` (`MaterialFlag`), not variants; the index of an absent map is that of a white texel, so it may be sampled all the same. An image not
prepared, an `occlusionMap` left over and a `normalScale` beside a normal map are refused by name: a row has no place for them.

**A type of one's own** begins from it (`README.md`, 3); of a slot without what the type asks for the refusal names it.

- **Coverage cannot differ between passes**: the prepass and the shadow call the same `surface` for its alpha. A type never computes light, so lamps will not change it.
- `movement = VertexMovement(glsl, reach)`, a text of its own with `vec3 moved(VertexPoint at, P own)`, moves vertices in all passes, `reach` metres at most: an
  object is culled by a sphere so much larger, and has the version of one that stands still. With `inout VertexPoint at` it sets the normal, the uv and the colour of a vertex as well: what a small triangle would count in each pixel is counted at its corners, as grass does. Its shadow moves too, see `movesShadow` in section 5. Two texts, for a vertex shader has no derivatives and does not compile what
  reads textures by them.
- **Thin things, `diffuseTransmission` above 0, have shaders of their own** (`MaterialVariant.Thin`, `const bool isOfThin`). One shader for all asks for each lamp whether a light behind counts, and made scenes without such a thing
  dearer: `cabin-three` by 6.3 % ±0.9, `town` by 1.9 ±0.4 (GPU of the frame, RTX 4080). With their own it is 0.8 ±1.1 and 0.0 ±1.4. Trees that have a share cost `cabin-three` 5.5 ±1.4, a wood and a meadow of nothing but them 11 (`cards-low-sun`, 0.036 of 0.357 ms). A type of your own that sets `s.diffuseTransmission` itself needs a material with some of it. Rays ask as they meet a thing.
- **Glass with a hue has shaders of its own too**, `MaterialVariant.Tinted`: `tinted.frag` writes the light of the pane and, as a second output, what it takes of each channel behind it; the card blends by both
  (`VulkanBlend.PremultipliedByChannel`, `dualSrcBlend`). Grey glass keeps `blended.frag`, its bits and its price. The two have no common piece: with `taken` a `vec3` in one the glass of `cabin-three` was 3 % dearer, 1.24 → 1.28 ms, from both sides.
  A replaced `lit` serves both, for `Lit.behind` stays the mean and the hue is `tintOf(s)`; one of `blended.frag` changes grey glass alone.
  - **By the colour, a map of colour, or one in the slot of a type of one's own**, `MaterialVariant.of`: a map counts though it may be grey, for its texels are not read. A hue that only vertices or GLSL bring is not known beforehand: such glass takes the mean.
  - **Why not two draws**, one that multiplies and one that adds, which every card can: a pane is then two draws and two pipelines in the sorted order, and within one mesh all of the first comes before all of the second, so the sheen of the far side of a cover
    is not darkened by the near one. A copy of the picture to read from is a resolve for each pane.
  - **Without `dualSrcBlend`** the pane is grey by the mean, as all were, and `notes` says so. Direct3D 10 asks it of a card, so on a desktop it is to be expected; not every phone has it.
    One colour in the pass is all that it allows (`maxFragmentDualSrcAttachments` is 1 on most), and `kept` has one.
  - **Price**: four panes over the whole of 1280×800, MSAA 4: `main/kept` 0.158 → 0.162 ms on the RTX 4080, +2.6 % ±0.6, and the frame of the Steam Deck 5.39 → 5.42, +0.6 % ±0.1. Covers and windows of a car (`tinted-car`): 5 % of 0.08 ms of glass.
    A scene whose glass is grey: `cabin-three` +0.6 % ±0.6 of 1.25 ms of glass, its picture the same to the bit. In the sorted order a change between grey and coloured panes is one call more, as any other pipeline is.
- State and sides come from the `Material`, so one type serves opaque and cut-out. Transmission sends it to the blended pass (the formula is in `prostor-model`).
- **A pipeline is made when a material that needs it turns up, and before it is drawn by.** `DrawKind` is the type, the coverage (`Opaque`, `CutOut`, `Marking`, `Blended`) and the `MaterialVariant`; `ScenePipelines` holds the
  kinds it has met, the formats, what is mirrored (`SceneMirroring`) and whether views and picks were asked for, and makes each for each of the others in whatever order they come (`MetByScene`). A shader is compiled with the
  first pipeline of its program (`WantedProgram`).
- **When is the choice of the program**, `ShaderCompiling` of `Scene` and `ProstorApp`; the engine does not choose by the card or the load. Both are one way of making them: `Beforehand` meets all kinds of a type where `WhenNeeded` meets one.

  | What | `WhenNeeded`, the default | `Beforehand` |
  |---|---|---|
  | opaque things of the standard type, the background, the depth of maps of shadows | the constructor, or `prepare(formats)` before the first frame | the same, and all else of the standard type |
  | a model | `load` makes the kinds of its materials, for a switch of versions too, and returns after it: the first car that comes near waits for nothing | `load` makes all kinds of its types |
  | `change` into a kind that no material was | in `change`, and the frame waits | nothing is made |
  | a list that mirrors the sky where those before mirrored the world, or the other way | in `prepass`, and the frame waits; an app makes it beside its frames | nothing is made |
  | another number of samples or format | `scene.prepare(formats)`, by an app beside its frames | the same |
  | views, picks | when first asked for | the same |
  | passes of pieces, with `hasMeshlets` | `load` or `loadLevels` of the first mesh that goes by them | `prepare(formats)` |

  `scene.prepare(materials)` makes kinds before a `change`, behind a loading screen say. **A frame that has waited is told of**: `scene.shaderHalt` has the cause, how many and how long, and an app says it by `tell`.
  A change whose shaders do not compile throws, and changes nothing.
- Kinds are not told apart further: a pipeline is for one side and for two, for a second state takes a driver 0.1 ms; what opaque things and cut-outs are lit by is common to both, the depth of opaque ones to all types without a movement.
  **A draw whose pipelines are not there is refused by name**: a compilation in a frame that nobody hears of would be a silent loss of several frames, a thing left out a silent hole.
- **Rejected**: to make in the background, after the first picture, the light of things in the middle of a switch, with the plain one in its place until then (right, for the depth has given each sample to one version):
  the whole street of `engine/DESIGN.md`, 10, was there after 5.6 s and not 7, for as much work, stand-ins and failures that belong to no call. The simpler way was taken.
- **The time of all kinds** (`Beforehand`), of shaders that no cache has seen, for the standard type and three of one's own, 72 pipelines for 4 samples a pixel, medians of 5: on the RTX 4080
  1750 ms on one thread, 1020 on two, 580 on four, the standard type alone 450. With glass of a colour there are 80, and on four threads it takes no longer, 611 ms against 609 (2026-12-28). Before thin things had theirs, 56 pipelines, it was 1090, 650, 370 and 290: a scene without any pays too. On the Deck, not measured since, 990, 580, 420 and 210.
  Glass was 70 to 90 of 240 on the 4080. A sixth to a quarter of all is GLSL. With one sample it was 0.56 of it. Each number of samples that a program may turn
  to is prepared apart (`MaterialPipelinesBenchmark`, 2026-12-25, without an `executor`).
- **What one program costs is its fragment shader** (RTX 4080, driver 595.99, one thread, a cache with nothing in it, 2026-12-26): 1.5 to 1.9 s with rays, 0.4 to 0.55 with the sky in their place, 0.6 to 0.7 with rays and `PlainLighting`:
  the light of lamps and shadows is written into it twice, for the surface and for what a ray meets. The driver works side by side well up to 8 threads, 16 such programs in 9.9 s of the clock and 40 of the processor on 4, 6.8 and 53 on 8, 6.3 and 97 on 16: so helpers stay four.
  In vain: `VK_PIPELINE_CREATE_DISABLE_OPTIMIZATION`, `VK_EXT_shader_object`, `VK_EXT_graphics_pipeline_library`, no gain; `turns` = 1, 5 %; spirv-opt by shaderc takes 0.3 s off the driver and 0.7 s of its own for each, at every start.
- **Programs are made side by side, by the thread that calls `load` or `prepare` and the threads that `executor` of the scene has free**, four or a quarter of the processor at most, for all types and callers together. The caller never waits
  for a thread, so an executor of one, or one that is busy with models, is enough. A driver takes its time for the first pipeline of a program, not for its other states, so a program is not divided. An error is the one that making them one
  after another would throw, and an interrupt ends it when what was begun is made: a pipeline cannot be given up in the middle.
- **A mistake in a text** names the type and the line of the text: `material type 'road': road:3: error: …`; of a movement `flag, moved:2`. What is wrong with the text as
  a whole, no `surface` in it or a bracket left open, is found by the line after it: `after road:1`.
- **All shaders take one push, `ScenePush`**, 120 bytes of the 128 that every card has: addresses of the records and streams, of `own`, of the sky, of the `FrameLight` and of the reflections, the lights, `samples` of the target. So one shader
  serves every number of samples.
- **`sampled(own.map, uv)` reads a map as its `Texture` says**, `wrapU`, `wrapV` and `smooth`: what `maps("…")` gives has the index of the sampler beside that of the image. An image put into `P` otherwise,
  `image.whole.texture`, is read smooth and repeated. For another sampler `P` has a `GpuSampler`, from `device.samplers`, and calls `sampled(map, sampler, uv)`. Mips are chosen by
  the derivatives of the uv, so in a branch that goes both ways inside one triangle a text takes `textureGrad(sampler2D(textures[nonuniformEXT(imageOf(map))], samplers[nonuniformEXT(samplerOf(map))]), …)`; never `textures[map]`. With anisotropy the driver of the RTX 4080 blends two
  mips over half of the way alone, by `textureLod` too: tests compare whole levels.
- **Two sides**: the back of a surface has the whole frame turned over, normal, tangent and its sign, so a bump seen from behind is a hollow.
- **Specular anti-aliasing**: normal maps are widened into roughness by the import; curvature by derivatives of the interpolated normal in the shader (Tokuyoshi,
  Kaplanyan 2021). Bumps of 5 pixels, roughness 0.15, moved by parts of a pixel: a pixel is off its mean by 0.23 of the picture's, without it by 3.24. The price is a
  highlight spread wide: a bumpy mesh has 0.27 to 1.0 of its brightness where it mirrors the sun or nearly so, the least at bumps of 1 pixel, and up to 1.4 farther
  aside. A normal map under a pixel is 1.5 as bright as from near, without the roughness of its mips 38 to 76.
- **A lamp that shines along a surface with relief**, `Surface.evenNormal` and `normalInLight` of `brdf`: relief has black specks wherever it leans more than a lamp stands high, and headlamps 0.6 m up stand 3° high 11 m ahead. Shadows have no part in it: it was the same
  without them, with ten times their bias, and with a ground that casts none. Under a sine of 0.7 the normal goes over into the even one. Of the turf before the car 28 % was black, by 0.5 still 1 %, by 0.7 none, and on the screen its mean is within 4 % of that without relief. The sun keeps the whole relief: the sky lights what it leaves.
- **A normal map under a `Material.uv` that rotates or mirrors**: tangents follow the uv of the mesh, so the shader turns the x and y it has read back,
  by the directions alone: a texture repeated three times is as steep as before.
- **Changing**: `town.material("paint")` is a `SceneMaterial`, and `scene.change(paint, paint.value.copy(roughness = 0.1))` sends its row; if that moves it to another
  bucket, all objects are walked once. `town.parameters("road", wetRoad)` is a `SceneParameters[Wet]`, apart from the material because only who names the type knows
  its `P`; `scene.change(road, Wet(level, puddles))` sends its 8 bytes, every frame if need be. A live picture (a mirror, a rear camera, a screen) is a `GpuTexture`
  in such parameters, with `1 / scale` beside it to get cd/m² back; seen small it needs its mips (`tone/README.md`).

- **Shaders of the scene are replaceable** (`glsl/README.md`, "Shared GLSL"): `new Scene(new ReplacingCompiler(glsl, …), …)`. What a program is likely to want: `lit`, the light on a surface;
  `brdf`, what a surface makes of it; `surface`, the standard material; `position`, where a vertex is, in depth and colour alike; `background.frag`; `samples`, the pattern of a switch;
  `cull_view`; `lod_by_error`; `surface_light`, which `lit` and rays have in common. A piece whose name ends with `_switching` is of the shaders that draw what switches its version. The texts of a
  type of one's own are pieces too, `road` and `road, moved`. A `lit` of one's own compiles under any lighting; it has shadows and lamps if it asks `sunShare(push.light, i, at.place, triangleOf(at))` for the light `i` and
  adds `lampLight(push.light, r, at.place, triangleOf(at), dFdx(at.place), dFdy(at.place))`, with a `triangleOf` as the text of `lit` has.

## 7. What moves
- `SceneNode` mirrors a node of the model: parent, children, its place, `copies`. A root has an array of places, one or as many as the forest has trees, and a node
  inside stands as many times. A root of the model that has a place of its own gets a node above it, or `move(car, pose)` would throw that place away. Slots are given
  mesh by mesh, so a node has a range of objects for each part, not one: a `ScenePart`.
- **A node under a node** may come later: a model or an empty place, `add(…, under = node)`; under a forest each tree gets its own. It moves, hides and is removed
  with those above it, and is of their exclusion group.
- **Vertices of this frame**, a `LiveMesh`, of a flag, a tyre, a skin.
  The next `select` copies them in its list into the range of the mesh in the pool, 28 bytes a vertex and 4 more of `flag.colors` where the mesh was made with colours, so all passes, and rays too, see an ordinary mesh, and frames in
  flight keep theirs. Between `update` and that `select` nobody writes. `update` finds the bounds itself: with a sphere from the program one mistake in it makes a
  thing vanish at the edge of a display, and a look at every vertex refuses what is not a number. Of versions there is the finest alone, for the errors of the others are
  those of the mesh at rest. The import puts vertices into an order of its own: who writes them by number makes the mesh with `Mesh(…)`.
- **A mesh bent by bones**: each vertex has up to four bones and their shares, `Mesh.bones`; the program says each frame where the bones are.
  - **A bone takes a vertex as it lies in the mesh to its place in the space of the node**: with `Placement.id` it stays. So a part built in code lies in the mesh as in a frame of its own, and its bone is where that frame is
    now. A file that tells the bones at rest needs `Placement` of the bone times the inverse of that at rest: the program or the reader multiplies them, in doubles.
  - **The pose is of a loaded model**, one array for all its meshes with bones, 65 536 at most: all that stands of the model stands so. Things in different poses are loaded each for itself. Before the first `bend` all bones are `Placement.id`.
  - **Bent once a frame, on the GPU**, by a compute pass in the list of `select` into the range of the mesh in the pool: depth, displays, shadows, mirrors and rays see an ordinary mesh. Not bent: a
    mesh whose own bones stand as they did, whatever others of the pose do, so what turns always, a propeller, is a mesh of its own, and in a node of its own, for all that is in the node and below it counts as moved, for its shadow too; a thing that no view may see (`show`, `seenIn`), until it is shown.
  - **Blended linearly**: two bones apart stretch what is between them, a twist by θ thins the middle by cos(θ/2). Normals and tangents turn as the bones do, and do not know of a stretch.
  - **Its bounds are found by the engine**, from a box of the vertices of each bone, on the CPU in microseconds: never too small, for a blend lies between the places that its bones alone would give.
  - **Another mesh while this one is drawn** is another model: `app.build` makes it on the loading thread, and when `isLoaded` the old one is closed. `LoadedModel.bend` does nothing before.
  - **Versions** come from the import as for any mesh; it knows the bones, and a tube that is straight at rest keeps the rings it bends at (`import/DESIGN.md`). The error is that of two trial poses, metres at rest, and grows with the thing.
  - **Bones or nodes?** Rigid parts that are few are cheaper as nodes, `turn` or `move`: a node costs a record a frame, a mesh with bones all of its vertices, and a structure for rays too. The plane of `islands`, 11 bones in 7 meshes: 0.003 ms of the GPU, 0.03 with rays, 2 µs of the loop. Bones are for what bends, and for so many parts, or so many
    materials of each, that draws are what costs: a part with three materials is three draws, and joined ones are one a material.
  - **At rest for ever** are a mirror and what glows and lights others, if their mesh has bones: their glass and their area are looked at once.
  - **A skin of glTF is not read yet.** The reader would need `skins` with their joints and inverse poses at rest, `JOINTS_0` and `WEIGHTS_0` into `BoneStream`, the joints as nodes of the `Model`, and bones in prepared files, which refuse them now.
  - **The price**, eight things of 72 000 vertices and 150 bones that all bend in a frame (4080, 2026-12-24, `bent-large` of `bench`): 0.03 to 0.04 ms of the GPU, 0.12 more where rays are on, 0.56 on the Steam Deck at 1435 MHz; of the loop 0.10 ms on a busy machine, 0.04 of them in `bend`. One that
    stands costs nothing.
  - It takes 28 bytes a vertex for its places at rest and 16 for its bones, more than an ordinary one, out of the same buffers and the same `SceneLimits`.
- **Exclusion group**: `group` is the number of the tree an object belongs to, another one for each stand of a forest. `scene.groupOf(node)` makes one of a part of a tree, too. A thing is in one, that of the outermost node ever asked about, so the
  number of a node may change: ask in each frame.

## 8. What a scene tells of itself
Two questions, asked between two frames, with a window or without one: why a thing is not seen, and what is drawn.
By hand, for any viewpoint, `picture` for its samples and its size:
```scala
val why = scene.explain(viewpoint, picture, wheel)                          // waits for the GPU
if (!why.isSeen) println(why)
val counting = scope(scene.count(viewpoint, picture))
val counts = counting.await()                                               // or `counting.ready`, which never waits: null until it is there
println(counts.displays(0).triangles)
```
- **`explain(node)`** answers for the node and all below it, at one of the stands of a forest: does it stand in the scene, is its model loaded, which node hides it; of each part the material, the bucket, the version
  with what chose it, and for each display and mirror whether it is drawn, where, or which side of the view it is beyond and by how much; whether it casts a shadow, and in the maps of what stands or of what moves.
- **The GPU is asked, not a copy of its rules**: the question is a list of its own that selects and culls once more by the same passes and is read back, so a `LodRule` of one's own is answered for too. It is the
  scene as it is now, seen by the viewpoint of the last frame. The reason, the side and the metres, is found beside it on the CPU, from the same sphere and planes.
- **The next frame does not know of it**: changes of the scene go up earlier, and what a track of casters is told waits for the frame. Without a question a frame has no pass, no branch and no byte of it.
- **Values, then text**: `SceneExplanation` and `SceneCounts` are immutable and hold no resources; `toString` is their text.
- **Drawn is not seen**: what is on a screen is `Seen`, `Covered`, behind other things of the scene in every pixel, or `Pixelless`: its back is turned, it is smaller than a sample, all of it is a hole. What covers it `ProstorApp.explain` finds by a `pick` at its centre, one list more. For that the
  question has a depth of its own, as large as the picture, and draws into it the part alone, then the scene, then the part once more, with a query of occlusion each time.
  - What a program draws by passes of its own is not in that depth. A thing that leaves no depth, glass, covers nothing.
  - 256 parts are tested, the largest on the displays; the others, those in mirrors and markings, which lie in the surface under them, are `Drawn` and no more is said.
  - Of light it says nothing: what is black at night is seen.
- **A view is wider than its screen** with a `border` or frames between monitors: "on no screen, for the glare". Such strips are counted apart. A thing on a screen has the pixel of its centre, for `app.pixel(x, y)`.
- **Counts** are of each display, of each strip behind a frame and of each mirror: objects drawn, beyond which side the others are, how many are not for this kind of view, past their end or before their begin, how many switch; draws, triangles; the same by
  bucket and by mesh and version, the dearest first. With `skipsCovered` those behind other things are told apart, as the last frame of the same eyes has found them. `draws` are the commands of the pass of colour, and the depth draws the solid ones once more. Hidden ones are told once, for the scene.
- **Maps of shadows** are kept from frame to frame, so only the frame that draws one can count it: `ShadowCuller.isCounting`, `light/DESIGN.md`, 4.
- Not inside the body of a frame, whose list has selected and is not submitted: refused by name.
- **It costs** who asks, on the RTX 4080 with other work on the processor (2026-12-23): `count` of 100 000 objects on one display 3.7 ms till the answer, most of it the reading on the thread that asks, in `ready`;
  of a street of 956 on three displays, two strips and three mirrors 1.8 ms. `explain` of 6 parts there 3.2 ms, and for that time a depth as large as the picture with its samples.

### What is under a pixel
`app.pick(x, y)`, or `scene.pick(viewpoint, x, y)` for any eye, without a picture: one that looks down from a thing finds what it would drop on. A list of its own, as those above; the next frame is the same to the last bit.

- **The passes of a frame, for 9×9 pixels**: `select` by the viewpoint of the frame, so the versions are its own, a cull by a camera whose window is those pixels, then `pick.frag` with the surface and the movement of each type of material.
  Holes, bones and GLSL that moves vertices are right without a word of them here. The camera goes on past the edge of its display: at a seam what stands just over it is found by the same eye.
- **A pixel is 5×5 texels of one sample**, not the four samples of the frame: a thing 0.2 pixels wide is found wherever it stands, no sample has to be read out of an image of many, and the middle texel has the place that `app.pixel` tells.
  The edge of a cut-out is 5 times sharper than in the frame, so at the very rim of a leaf the two may differ. In the middle of a switch one of the two versions is taken.
- **A texel is `Rgba32Float`**: the place, and the 28 bits of the object as those of a float that is neither 0 nor a NaN. A depth would be a second image to read, and that of a marking is moved by its bias, here five times that of the frame, whose pixels are five times wider: with the bias of the frame a marking 5 cm under a road was behind it.
- **Four layers in one list**: each pass leaves out the objects that the layers before have in this very texel. An object is a part of a node, so a car seen from the side may fill all four: **`without`** leaves out whole nodes, a bit for each object. Rejected: layers of whole
  things, for a town out of one file is one thing. All that is drawn hides what is behind it, glass too, unless under 0.05 of it is there.
- **Order**: those in the pixel by the distance, then the others by the pixels from it. Of a texel the depth decides, so a marking comes before the road it lies in.
- **A mirror is its glass**; the way on would be another question from the image of the eye.
- **Cost**: 0.45 to 0.75 ms till the answer in `street`, `street-night` and `town` (35 000 objects) of `bench` at 1280×800, 0.1 to 0.3 of it on the CPU (RTX 4080, 2026-12-24, medians of 600). The card was shared, and in its busy minutes the medians were 0.8 to 1.7. Right after a frame, whose work is waited for, 0.5 to 3.2.
  One layer against four, both of 36×36 texels, quiet minutes: 0.34 to 0.41 against 0.48 to 0.59.
  The pipelines are made by the first question, 10 to 120 ms, or by `preparePicks`. 0.3 MB of images and readbacks are kept for the next one; a frame without a question has no pass, no branch and no byte of it.

### Numbers in place of light
The same draws painted by a quantity, `app.view` of a `ProstorApp`; what each `SceneView` tells is in `docs/faults.md`, 2. `Overdraw` counts what is solid once and each marking and glass over it once more; `Layers` counts as if no surface hid another: what the depth may cost, and leaves and
hidden things make. A triangle that goes behind the eye is magenta in `Triangles`.

- **A pass of its own, after the frame**: the light is drawn as ever, then `SceneViews` draws the lists of the frame once more over its depth into a picture of numbers and paints that over what each window shows. So cut-outs, switches and
  things that move are those of the frame, no shader of light has a branch for it, the eye and the times of the passes go on as they were, and exposure, glare and tone never touch a colour: it is one number at any hour.
  Without a view there is no pass, no pipeline and no byte of it; with one, 8 bytes a sample. A view adds 0.3 ms to the 0.8 of the street at 1280×800, `Layers` 1.9, for leaves lie dozens deep there (RTX 4080, 2026-12-24).
- **One shader for all views**, `view.frag`, for each type of material, with the surface and the movement of the type: the first view compiles it beside the frames, which stay lit till then, and any other view is there in the next frame.
- **Samples are averaged, then painted**: a sample without a number leaves the pixel darker and its number as it is, so an edge has no false colour. A switch is 2.5 on its half way; a thing that comes or goes by a `NodeLod` keeps its version and gets darker. A node that is itself a version adds its number among them, so the first far one is cyan.
- **`Rays` and `RayLight` trace anew** what the picture has traced, by the same function `raysMet` of the `SceneReflections`, so with such a view rays are paid twice. A type that is not `isTraced` gets a piece that gives 0 and no ray query. `Rays` counts
  queries: `perPixel`, and one for each further turn, a pane that a ray goes through among them. `RayLight` is what they add to the eye by the exposure of the picture, before the air and without the share of the sky that `mirroredLight` mixes in; both add up all that lies in a sample.
  The lists of a frame with rays switched off have no `RayFrame`: 0 and black.
- What is blended is seen in `Overdraw`, `Layers`, `Rays` and `RayLight`; in others a pixel tells of a marking or a glass only if it hides over half of what lies behind it.
- What is not of the scene has no number and is black: the sky, smoke, lamps far away, passes of the program. A mirror tells of its glass.
- **A view that cannot be has a reason**, `SceneViews.refusal`: `Triangles` needs `VulkanFeature.Barycentrics`, `SunMaps` and `Lamps` a scene whose `lighting` has a `viewGlsl`, `Rays` and `RayLight` one whose `reflections` have `sendsRays` and are possible on the device.
- Without a `ProstorApp`: `scene.views.prepare(targets)` on any thread, `scene.views.draw(list, draws, view, light)` after `blended`, `scene.views.paint(list, pass)` over what is shown.

## 9. Bounds, Steam Deck, 1280×800, MSAA 4, 100 000 objects, 20 000 in view
Memory: records 9.6 MB, `chosen` 0.4, counts 0.1 and 6.4 for commands and lists a view, for each set in flight; on the CPU spheres 3.2 and slots 3, nodes 200
bytes each (measured). The bus gives 88 GB/s; 60 are assumed where a number is not measured.

| Step | MB a frame | ms by the bus |
|---|---|---|
| 1000 moved objects | 0.2 (all 100 000: 19, see below: not what this is for) | 0.00 |
| `versions` to `commands` | 9; three views 12 | measured, see below: 0.30, three views 0.51 (RTX 4080: 0.03, 0.04) |
| 1 million triangles in two passes: indices, positions, surfaces | 12 + 17 + 11 | 0.7 |
| MSAA depth and colour, uncompressed, with the resolve | 106 | 1.8 |
| textures, 3 maps a pixel | 25 | 0.4 |

A selection with its culling when nothing moves, eight buckets, a sixth of the objects seen by a display, µs (`SceneCullerBenchmark`, 2026-12-23):

| RTX 4080, Ryzen 5950X / Steam Deck | 10 objects | 1000 | 100 000 |
|---|---|---|---|
| GPU, one display | 10 / 25 | 14 / 47 | 27 / 299 |
| GPU, three displays | 11 / 28 | 15 / 49 | 37 / 515 |
| CPU, one or three | 6 / 8 | 5 / 8 | 6 / 8 to 15 |

100 000 objects at once, 2026-12-23, ms; the GPU puts the changes into place in 0.02 to 0.18 and in 0.3 to 0.8, from run to run:

| RTX 4080, Ryzen 5950X / Steam Deck | `add` | `move` | `update` | `remove` |
|---|---|---|---|---|
| a forest | 0.8 / 2 | 0.7 / 1.4 to 3.4 | 4 / 7 to 10 | 0.8 / 2 |
| single objects | 10 to 12 / 23 | 2 / 4 to 8 | 8 to 10 / 14 to 31 | 4.5 / 13 to 22 |
| cars of a body and four wheels | 9 to 10 / 20 | 5 to 8 / 8 to 14 | 9 to 13 / 20 to 27 | 7 / 20 |

**Live meshes** (`tools/bench times --alone live live-large`, 2026-12-23), ms, RTX 4080 with Ryzen 5950X / Steam Deck at its 1040 MHz: half a million vertices, new in each frame but not
written by the program, take 4.2 / 4.3 of the CPU for the frame and 0.08 / 0.30 of the GPU for the copies. Five flags of 2000: 0.34 / 0.94 of the CPU with their waving, 0.014 / 0.008 for the copies.

**Glass** (`tools/bench times --alone glass panes`, 2026-12-23), MSAA 4, µs on the GPU, RTX 4080 / Steam Deck: a pane over the whole display of 1280×800 19 / 480 each,
a thousand small panes with four large ones at 960×600 32 / 810 in all.

Single objects take 11 ms more on the first machine while the JVM touches pages of its heap for the first time; `-Xms` with `-XX:+AlwaysPreTouch` moves that to the
start. What is left is a `SceneNode`, a `ScenePart` and their arrays for each, 0.4 KB: thousands at once are a forest, one `add` of many places.

Measured: 20 000 boxes cost the Deck 0.9 ms of depth and 1.4 of colour, 0.5 of it the empty pass. Not measured in the scenes of `bench`: one display
without **the prepass**. If that is faster, opaque plain buckets may write depth in colour instead, a choice a scene.

**A street of models** (`tools/bench times --alone street street-finest street-bare`, and each with `-three`, 2026-12-23): 10 335 objects, 3500 trees, 3000 bushes, 40 driving
cars, lanterns, rocks, MSAA 4, no lamps and no shadows, 7786 objects in view, 9707 of three displays; ms, the Deck at its 1600 MHz, the RTX 4080 at 2780 to 2800:

| | RTX 4080, 1280×800 | RTX 4080, 7680×1440, three displays | Steam Deck, 1280×800 |
|---|---|---|---|
| triangles in view | 1.7 million | 3.3 million | 1.7 million |
| changes, versions, culling, commands | 0.02 | 0.03 | 0.05 |
| depth | 0.27 | 1.15 | 3.9 |
| colour | 0.28 | 1.08 | 3.4 |
| resolve | 0.01 | 0.20 | 0.21 |
| **GPU** | **0.60** | **2.6** | **7.7** |
| the same with the finest versions, 16 to 17 million triangles | 4.2 | 6.0 | 18.9 |
| without trees and bushes, 0.8 to 1.2 million | 0.19 | 0.95 | 2.1 |
| CPU, with 40 moves | 0.2 | 0.25 | 1.0 to 1.4 |

- **The bounds set before it was built are met**: 8 ms on the Deck, where it takes 7.7, and 4 on three displays of the RTX 4080, where it takes 2.6. The Deck has nothing left for shadows and lamps at 8 ms: the same street by night, with
  the sky, the meter and the glare, takes 9.3.
- 100 000 objects by eight buckets (`crowd`) cost the Deck 0.22 ms from versions to commands; the bound was 1.
- Ten objects cost 10 µs of passes on the RTX 4080 and 25 on the Deck (the first table) that drawing them directly would not. To be no slower than that was a bound too, and it is missed by so much.
  A direct draw was not measured beside it.
- **Leaves are the dearest still**: a quarter of the pixels took off only a third of the time of the trees, and anisotropy costs nothing: so it is small triangles of
  cut-outs, 2 to 4 ns each in depth against 0.3 of an opaque one.
- **Small triangles of opaque things**: versions by one pixel make the frame of the 4080 2.3 to 7 times shorter. `pixels = 4` in place of 1 gains nothing more there.
- A warm frame allocates 1.3 to 2.1 KB a display, its `GpuView` and the planes of its culling, and nothing that grows with the scene. The first 2000 to 6000 frames of a program allocate 10 to 20 KB each, mostly
  the calls of LWJGL through FFM, until HotSpot has compiled them.

**What a solid pixel costs** (scenes `road-noon` and `road-moon` of the bench, 2026-12-26): a road through grass and trees of cards from the seat of a car, 7680×1440 on three displays, MSAA 4, the RTX 4080; `main/color_over_depth`,
ms, each part taken out of the text of the shaders alone, ±0.01 by turns with the whole. The parts do not add up: what is taken out frees registers for the rest.

| | noon | full moon, lanterns, headlamps |
|---|---|---|
| **all** | **1.75** | **3.81** |
| rays from the paint, a quarter of the picture | 0.66 | 1.14 |
| lamps; their shadows alone | 0.08; 0.07 | 2.07; 1.16 |
| the sun or the moon; its shadow alone | 0.37; 0.29 | 0.46; 0.36 |
| the air | 0.20 | 0.26 |
| the sky in dull things | 0.18 | 0.23 |
| textures | 0.16 | 0.26 |
| the light of the sky by the normal | 0.14 | 0.17 |
| none of all this: triangles, their edges, the background | 0.37 | 0.37 |

- **What a program may give up**: `hasRays` or fewer `RayMaterial`, 1.2 and 1.9 of a frame of 4.5 and 7.6; `Tent5` for all shadows, 0.34 of the second; `leastLux`, 0.57 of it, all that the shadow of the moon costs;
  `specular = 0` for what mirrors no sky, a cabin or leaves, whose pixels skip that part.
- **What was spared without a setting**, 1.98 → 1.75 and 4.10 → 3.81, glass 0.67 → 0.54 and 1.30 → 1.06, the frame 4.88 → 4.48 and 8.16 → 7.57: no air within a few metres (`sky/DESIGN.md`), no sky asked where nothing is reflected,
  what a surface sends of the sun before its shadow, none asked if that is 0, and no walk by the cells without a lamp in the list.
- **Such a gain is of registers too, and turns with the scene**: the glow of a surface added before the lamps was 0.06 less here and 0.10 of 0.51 more in `town-three`. So a change of these shaders is measured in all scenes. The leaves of
  `floor-grid` are the one place that got dearer, 0.62 → 0.73, and only without all of it are they as they were.
- **The whole frame, mirrors and glass with it**, 4.45 at noon and 7.59 by night, each part taken out alone (±0.03); the glass is that of the main displays, `main/kept`, 0.53 and 1.05:

  | | noon: frame, glass | night: frame, glass |
  |---|---|---|
  | all glass | 0.74, 0.41 | 1.54, 0.94 |
  | what is mirrored: the sky and the rays | 1.47, 0.18 | 2.24, 0.12 |
  | rays alone | | 1.84, 0 |
  | of them: after the first thing met; lamps at what is met | | 0.90; 0.71 |
  | the sun or the moon; its shadow alone | 0.61, 0.11; 0.49, 0.09 | 0.73, 0.14; 0.59, 0.09 |
  | lamps; their shadows alone | 0.22, 0.10 | 3.28, 0.62; 1.55, 0.09 |
  | the air before glass | 0.16, 0.11 | 0.14, 0.07 |

- **What is mirrored last, after all other light**, the picture the same, was not taken. The compiler then keeps no number of glass in memory, in 128 registers in place of 96; why what is opaque gets so much dearer is not known, its registers and size stay:
  glass 0.53 → 0.44 at noon, 1.05 → 1.02 by night, 0.74 → 0.62 in `floor-grid`, but what is opaque and has no rays 1.02 → 1.37 in `street-three` and 0.52 → 0.82 in `town-three`. For glass alone it would be a second text of `lit`, for 0.03 to 0.12.
- **What costs a little of the picture and was left**, ms of the frame by night: lamps by `Tent5` and the sun as it is 0.27, by `Hardware` 0.59, with teeth; a ray that goes on only where the pixel shows enough of it (`raytracing/DESIGN.md`, 4) 0.19;
  no lamp on glass more than 26° off its glint 0.28, and glints that are lost, by up to 76 of 255.
- In vain: the lobe of a lamp before its beam, 0.02; no shadow asked, of the sun and of lamps, for less than 0.1 % of what a pixel has, 0.
- In vain: no shadow of the moon where it sends under 0.5 or 2 % of what a pixel has already spares 0.02 to 0.03 of 4.1, and lamps before the moon, which that takes, cost 0.12; no highlight where nothing is reflected, 0.03 more;
  the pixel's extent as one number for the beams of lamps, 0.07 less by night, which leaves the long side of a pixel of a far road out: not taken, though only 19 thousand of 11 million pixels differ, by 1 of 255.

## 10. What else rests on this
Many small maps of shadows have a culler of their own (`light/DESIGN.md`), for `SceneDraws` holds room for every object in every list. VR: two views of one list, section 4.
Each part has its test on the RTX 4080, the Steam Deck and llvmpipe, but for pieces of a mesh: llvmpipe does not count draws, so all goes whole there, and only the picture is tested.
