# prostor-loading: how it is made

Between `scene` and `engine`: it knows a `Scene`, a cache and an executor, neither a window nor an app. Why a world comes and goes as it does: `docs/worlds.md`.

| Class | What it is |
|---|---|
| `WorkBeside`, `BackgroundWork` | what is made for a change, one at a time; a piece of work that runs once and can be stopped |
| `LoopWorks`, `LoopWork`, `WorkProgress` | what is made beside a loop, a model or whatever the program needs; one of them; how far it is. No device |
| `LoadingProgress` | how far all of them are |
| `LeveledModel`, `LevelCost`, `SceneSize` | a model as fine as was asked for; what another grain brings and takes |
| `WorldStreamer`, `WorldPart` of `PartFile` and `PartModel`, `StreamedPart`, `StreamRule` | a world whose parts come and go; `WorldPlanner` reckons beside the loop what is wanted, a `StreamTask` loads one `StreamedThing` |
| `CellWorld`, `CellForm`, `CellSquare` | a world made by a function, square by square |
| `CellTree`, `CellGrid` | which squares are wanted, which are seen and which go; how squares of one form lie and are made together |
| `CellGroup`, `JoinedCells` | squares made by one task, told and then made; their one model |
| `CellMemory`, `SceneNeed` | by how much nearer finer forms have to end, reckoned from what squares have taken |
| `ModelReaders` | which `ModelReader` of `prostor-import` reads a file, by the ending of its name; glTF is one of them. Whoever takes a path asks it for a `ModelSource`, and knows no format |
| `ModelLoader`, `LoadedModel` | brings models into a scene while it is drawn; one of them, from the first moment to its close. Where versions have to be ready it stands, and `isLoaded`, once they are (`scene/DESIGN.md`, "Versions that are ready"); works without a loop, `isAtOnce`, do not wait |

- **Whether meshes are cut follows from the scene**, `scene.geometry.hasMeshlets`, as `compress` does from the device, both in `SceneImport`: with a parameter of each loader a file that one of them asked for cut and another uncut was prepared and kept twice. `WorldWarmth` has none: it warms the code of a scene that takes a mesh
  as a whole.

## Worlds by squares
- **A tree of squares, and only of those that are wanted**: the coarsest are in a table, each other one hangs on the square it is a part of. A turn looks at the coarsest within the reach of the next form and at what hangs on them; the coarsest that wait are gone through again when the eye has moved. No list of all cells is ever made.
- **A square opens** when all the finer ones in it cover their places, in one step, and closes, the finest first, before they go. What is above a square that is there stays, hidden: so the way back needs nothing to be made, and no order of coming and failing can leave a hole. `CellWorldSuite` flies and jumps about with makers that are slow, fail and have nothing, and looks at the scene in each frame.
- **Told, then made**: a task tells the boxes, whether a square is divided and what stands there; then the streamer makes it as an ordinary part, whose owner is the world of squares: the planner never lets it go. Squares with nothing are told and are no part.
- **What goes first** has the least distance, and for each finer form as much more as the finest reaches. The coarsest and the finer ones share the tasks half and half, or a jump at the start would wait for the whole world. By share of the reach instead of the sum the near ones came as soon, but the pictures of `prostor-scenery` were others in some pixels, for equal depths are settled by the order in the scene.
- **Memory is reckoned and not felt**: the mean of what squares of each form took, times how many are wanted, beside all else in the streamer. So finer forms end nearer before the planner makes all of the world coarser, and come back as soon as the sum says that there is room, a step of 1.25 at a time. By the word of the planner alone they never came back.
- **A run without a window** has all of the coarsest told before the streamer makes one, then finer ones one by one: two runs are the same to the bit. A `follow` takes turns till all is there or the parts wait for a new frame: what was given back is free only then, and turns within one frame would never end on a full card.
- **Three times as many squares on their way as there are tasks**: with one and a half times the first start of `prostor-scenery` took 34 s and not 31.
- **Time of the loop**: showing and closing go on till `mostSeconds` are over, a square at least; each square is shown whole. After a jump over a city of 60 km a turn had up to 30 ms of work, 13 of them at most here and the rest in the drawing of what is new; turns of 60 to 130 ms were those that waited for a core.
