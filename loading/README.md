# prostor-loading

Models and worlds that come into a `Scene` beside a loop: a magenta box until the model is there, a model as fine as is needed, a world larger than the memory. A `ProstorApp` has all of it by `app.load`, `app.build`, `app.work` and `app.world`
([`engine/README.md`, 3](../engine/README.md#3-the-scene-and-its-models)); here is what a loop of your own calls, and what both have. How it is made: `DESIGN.md`.

## With a loop of your own
```scala
val works = scope(new LoopWorks(ForkJoinPool.commonPool))          // closed before the scene
val loader = new ModelLoader(scene, works, cache = new ModelCache(folder))
val car = loader.load(file, places)                                // or a `ModelSource`; returns at once; `car.root` is there from the first moment
while (isRunning) {
  works.update()                                                   // once a frame, on the thread that changes the scene
  loader.update()                                                  // after it: what is read by now stands in the scene, where rays run once they can meet it
  loader.expose(exposure)                                          // the box shines as bright by night as at noon
  drawFrame()
}
```
```scala signatures
works.begin(name, …)(make): LoopWork[T]                            // anything long, on another thread: `isDone`, `result`, null until some `update`
works.loading: LoadingProgress                                     // done, total, share, name, isGoingOn
new WorldStreamer(scene, limits, cache, executor, …)               // then `follow(viewpoint)` in each frame
```
**Meshlets**: into a scene made with `hasMeshlets = true`, an app says it, all comes in pieces that the import can cut, coarse versions and models of the program too (`import/README.md`). To keep one model whole load it yourself: `scene.load(ModelImport.prepare(model, executor))`.

## A format of your own
A program tells its app once how files with an ending are read, and they open as glTF does: by `app.load`, in a scene file, in a world, out of the cache, with progress and a box until they are there. Here `yard.boxes` has a line a box, `crate 1 0.6 1`:
```scala
val boxes = new ModelReader(version = 1, ".boxes")((file, files) => {
  def text(of: Path): String = new String(files.read(of).toArray(JAVA_BYTE), "UTF-8")   // a file that is not there is an error with its name

  val color = text(file.resolveSibling("colour.txt")).split(' ').map(_.toDouble)        // a file beside it: a change of it is seen too
  val paint = Material("paint", baseColor = LinearColor(color(0), color(1), color(2)))
  val parts = for ((line, i) <- text(file).linesIterator.zipWithIndex.to(ArraySeq)) yield line.split(' ') match {
    case Array(name, x, y, z) => MeshPart(SolidShape.Box.mesh(name, Pga3dVector(x.toDouble, y.toDouble, z.toDouble)), paint)
    case _ => throw new ModelException(file.toString, s"line ${i + 1}", s"'$line' is no box")
  }
  Model(Node("boxes", parts = parts))
})

def playBoxes(yard: Path): Unit = {
  val app = new ProstorApp("Yard", 1280, 720, readers = ArraySeq(boxes))
  app.load(yard)                                                                        // "yard.boxes"
}
```
```scala signatures
new ModelReader(version, endings)(read)                            // version from 1 on, more when `read` gives something else: the cache cannot see code
new ModelReaders(own)                                              // of `ModelLoader`, `WorldStreamer` and tools: `cache.prepare(readers.source(file), executor, settings)`
readers.endings; readers.readerOf(file); readers.source(file)      // `app.modelReaders`
```
- **Files are opened by `files.read(path)`**, those beside too, or the cache does not see that they change: [`import/README.md`, "A reader of your own"](../import/README.md#a-reader-of-your-own). It is called on several threads at once, for different files.
- **glTF is there without a word.** A reader of yours for `.glb` takes its place. Two of yours for one ending are refused; of `.boxes` and `.yard.boxes` the longer one counts; case does not.
- **A path is a whole file.** What moves in it is a node, `car.turn("wheel_fl", …)` by angles or by any rotor; one part of it alone is a `ModelSource` with a key.
- **All files that a model has**, to copy them for one: `readers.source(file).read(new ModelFiles(needs = found += _))` calls the reader, without a card and without a cache.

## Models as fine as is needed
A model far away needs a hundredth of its memory. `LeveledModel` is a prepared file whose meshes and images are as fine as was asked for, finer and coarser again: for a program that streams
(`docs/worlds.md`). One is enough for a file, at however many places it stands.
```scala
// a task of the program
val tree = LeveledModel.open(readers.source(file), cache, scene)          // reads the head, or makes the file; nothing is on the card yet
val cost = tree.costOf(grain = 0.3)                    // any thread, reads no file: what `comes` and what `goes`, geometry and bytes of images
if (scene.images.fits(cost.comes.imageBytes)) tree.prepare(grain = 0.3)   // reads, checks, copies

// the loop
if (tree.show() && !isStanding) {                      // drawn so from the next frame on, all of it at once
  scene.add(tree.model.nn, places)                     // the same `model` from the first `show` on
  isStanding = true
}
```
- **The grain** is what a pixel covers, in metres of the model at its own scale; 0 is all of it, and `tree.grain` tells what is shown. A mesh has the coarsest version that errs by less where it is drawn the largest, and those after
  it; an image has its levels from the first whose texels are no smaller than the grain, in the version of a mesh that spreads it the widest, and never less than 128 texels. So a picture may be softer than that of the whole model by up to a level of an image: who minds asks for half
  the grain, at four times the memory of images.
- **`tree.model`, its nodes and its materials stay the same objects.** Move, hide, paint, add and remove between `prepare` and `show` as at any time: what is prepared are bytes alone, and they come to the model as it stands then. After
  `tree.close()` there `show` does nothing and all is given back.
- **The last call of `prepare` counts.** What an earlier one has ready and nobody has shown is given back at once; one still on its way ends with `false`, and the next begins when it has. What changes is reckoned from what is shown.
- **Until the frames that draw the old are done both are there**, so what `comes` must fit beside all else. If it does not, `prepare` throws the `SceneLimitException`, and what is shown stays, as it
  does when a spoilt file is a `ModelException`: the next `open` makes that anew.
- **Always whole**: meshes and maps of materials with a `slot`, mirrors among them, for a program measures them. Lamps are not: the size of what glows is in the file.
- **Colliders** are not to be read from `tree.model`, whose memory is closed: a program reads them from the file by `app.work`.
- `app.modelCache` is the cache of `load`; one that is made anew for the same folder does not know what the app has used.
- What changes is read again from its beginning and not joined on the card: a third more bytes for an image, up to twice for a mesh. An image is one for all files that have it from the same level on.
- **What it costs** (RTX 4080 with a Ryzen 5950X, `LeveledModelBenchmark`): `island_tree_01` of `tools/models` takes 102 MB whole and 0.8 MB more than its coarsest at a grain of 0.1 m; `prepare` 82 and 0.5 ms, `show` 0.5 and
  0.03. `show` for 300 meshes and 100 images at 1000 places, among 100 000 other objects, 0.3 ms, 1.6 if another model has the same meshes, 13 the first time in a program, before HotSpot knows it (`SceneLevelsBenchmark`).

## A world of parts
**A world larger than the memory**: `WorldStreamer` brings the parts of the program into the scene and takes them away (`docs/worlds.md`). An example is in [`engine/README.md`, 3](../engine/README.md#3-the-scene-and-its-models).
- **A `WorldPart`** is a name, a box in the world around all of it, and what stands there: `PartFile(file, places)`, where a `ModelSource` may be in place of the file (`import/README.md`), and `PartModel(place)(make)`, a model that the program makes on another thread, each time and whole. How fine it is follows from the nearest point
  of the box. **A file is on the card once**, however many parts name it, as fine as the nearest of them needs.
- **What comes and goes**: `world.arrived` and `world.left` are of the last `follow`. A part comes when all of it is there, be it coarse, and its `nodes` are one for each of its things, each at all its places. What hangs on them, lamps and
  sounds, goes with them; what a program keeps of a part otherwise, bodies of its physics, it drops by `left`.
- **Lamps**: the first frame that has any takes 0.12 to 0.16 s, so let the world settle behind a loading screen. After that some 100 may come in a frame ([`light/DESIGN.md`, 1](../light/DESIGN.md#1-classes-and-a-frame-by-hand)); a part that has a thousand gets them over several frames.
- **`world.missing`** counts the parts that are wanted and have nothing in the scene yet, `world.isSettled` is true when nothing more is to come, all being as fine as it is wanted or as the memory allows, and what was still being read for closed parts is gone too: wait for it behind a loading screen, before a race and after a jump.
- **Too fast for the disk**: what has nothing goes first, the nearest first, so what is late is coarse and no hole. `world.secondsAhead`, 2, is how far `forecast` is followed.
- **When memory is short** parts that are not wanted go, the farthest first, and what is finer than it has to be gets coarser. If all that is wanted does not fit, all of it is as if it were farther away, `world.coarser` times; that is told once, with the
  name of the limit. Models of `app.load` count towards the limits and are never thrown out. What finds no hole that is long enough in the geometry is done without till the viewer has gone 100 m or needs another fineness of it.
- **How fine** is `world.rule`, a `StreamRule`: `GrainByPixels(seenTo = 20_000, pixels = 1)`, `WholeWithin(radius)`, or your own. `part.isKept = true` is whole at any distance: what an editor works on. `part.remake()` makes or reads a part anew,
  and what stood is shown until then; then all its nodes are others, and it is in `arrived` again, and so is each part that shares a file with it.
- **A file that cannot be read** is thrown by the next `follow` as a `ModelException`, or taken by `world.onFailure((part, why) => …)`; `part.failure` is the same. The rest of its part stands, and `part.remake()` tries again. A prepared model that is spoilt is made anew without a word.
- **A brick that puts parts of its own into the world of a program** leaves its rules alone: `world.add(part, rule)` has a rule of its own, `part.onFailure(why => …)` what of it fails, and `mostSeconds` of a `CellWorld` the time it needs. `world.onFollow(() => …)` is called at the end of each `follow`, whoever calls it, for there `arrived` and `left` are whole; what it gives is closed to stop that.
- **The time of the loop**: `follow` changes the scene till `world.mostSeconds`, 0.0005, are over, one thing after another, and the first in each frame goes on in any case. What is wanted is reckoned on another thread. Nothing is allocated in a frame when nobody moves. `app.world` takes 0.1 s the first time, for a small model comes and goes there: else Java
  loads the code of it within a frame, 4 to 6 ms where it is 1 now. Ask for it before the loop. Measured by `WorldStreamerBenchmark`: a world of 400 parts takes 0.01 ms a frame.
- **Prepare the files beforehand** (`import/README.md`): the first time a file is met it takes seconds.
- **`sceneLimits`** are needed, and `app.world` is refused without them: nothing refuses at the end of the memory, and buffers that double make long frames. More images than 16 384 want `VulkanNeeds.textures`.
- Without a window `follow` returns when all is there, so that two runs are the same.

## A world made by a function
`CellWorld` draws a world that nobody could list: a function tells what stands in a square of ground, and it is asked for small squares around the eye and for ever wider ones far away. Hills over 300 × 300 km (`sbt hills`, `sbt "hills forms"`), 870 squares for the 360 000 of 500 m that there are:
```scala
val land = new HillLand(hasForms)                       // heights as a function of the place, and the mesh of a square of them
val cells = CellRange.around(west = -150_000, north = -150_000, east = 150_000, south = 150_000, side = 500)
val world = new CellWorld(app.world, "hills 1", cells, CellForm.doubling(side = 500, most = 32_000), box = land.box)((cell, form) =>
  ArraySeq(PartModel(Placement.at(cell.middleX, 0, cell.middleZ))(land.model(cell))))
```
![hills, each size of a square in a colour of its own](../docs/pictures/hills.jpg)

Then `world.follow(viewpoint)` once a frame. It stands in `app.world` and is closed with it; that `follow` serves all that stands there, your own parts too, so call one of the two.
```scala signatures
new CellWorld(streamer, key, cells, finest, isDivided = _ => true, box = CellWorld.flat)(things)   // the three functions are pure, and called by many threads
CellForm(side, until = Double.PositiveInfinity, together = 1, isCached = false, name = "")   // wanted `until` so many metres from the eye; a list of them has the finest first
CellForm.doubling(side, most, isCached = false)        // each side twice the one before, wanted to seven times its own
world.shareOfAll; world.shareOfFiner; world.isSettled  // 0 to 1, for a loading screen
world.arrived; world.left                              // `CellSquare`: `cell`, `form`, `nodes`, of the last `follow`
world.squares; world.count(form); world.coarser
world.forms                                            // others may be put there between two frames, of another `until`
world.onFailure((cell, form, why) => …)                // else the next `follow` throws it
```
- **Each place is seen in one square**, never in two and never in none once the first is there: a square gives way when all the finer ones in it have come, and is back before they go. Until then the coarser one is seen. The coarsest are made first, those near by before the others.
- **What is made**: a `PartModel`, or a `PartFile` for what repeats, a tree, a post. A square that is told empty costs nothing; `isDivided` false, for open sea, says that finer ones have no more to show, and they are not asked for.
- **Several forms may have one side**: near a street with its kerbs, from afar its houses alone. Give them a `name`, and look at it in `things`.
- **`together = 4`** makes 4 × 4 squares by one task as one model with few parts, each still shown alone: for small squares that reach far. **`isCached`** keeps them on the disk: for what takes longer to make than to read; another `key` for all that `things` makes otherwise. In both all is `PartModel`, each at one place; a `PartFile` is refused.
- **Between two sizes** the edges do not meet: let the border of a square go straight down for a step of its net, as `HillLand` does.
- **`limits = LodLimits(most = 1)`** for the mesh of a square: the wider square is its coarser version, and with others these hills take minutes and not a quarter of one.
- **The box** is what the distance is taken to: a square with a mountain says so, for all that stands beyond 50 m over the zero.
- **When memory is short** all forms but the coarsest end nearer, `world.coarser` times, at most 4, and reach out again when there is room.
- **Threads**: while the coarsest come for the first time it asks the executor for up to ten tasks, two cores left free, later for a quarter of the cores.
- **The price**: with sides that double some 200 squares each, 1000 to 1500 in all, however large the world is, and as many places in the tables of the scene for each part of a square. Nothing is allocated in a frame when nobody moves.
