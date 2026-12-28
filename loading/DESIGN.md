# prostor-loading: how it is made

Between `scene` and `engine`: it knows a `Scene`, a cache and an executor, neither a window nor an app. Why a world comes and goes as it does: `docs/worlds.md`.

| Class | What it is |
|---|---|
| `WorkBeside`, `BackgroundWork` | what is made for a change, one at a time; a piece of work that runs once and can be stopped |
| `LoopWorks`, `LoopWork`, `WorkProgress` | what is made beside a loop, a model or whatever the program needs; one of them; how far it is. No device |
| `LoadingProgress` | how far all of them are |
| `LeveledModel`, `LevelCost`, `SceneSize` | a model as fine as was asked for; what another grain brings and takes |
| `WorldStreamer`, `WorldPart` of `PartFile` and `PartModel`, `StreamedPart`, `StreamRule` | a world whose parts come and go; `WorldPlanner` reckons beside the loop what is wanted, a `StreamTask` loads one `StreamedThing` |
| `ModelReaders` | which `ModelReader` of `prostor-import` reads a file, by the ending of its name; glTF is one of them. Whoever takes a path asks it for a `ModelSource`, and knows no format |
| `ModelLoader`, `LoadedModel` | brings models into a scene while it is drawn; one of them, from the first moment to its close. Where versions have to be ready it stands, and `isLoaded`, once they are (`scene/DESIGN.md`, "Versions that are ready"); works without a loop, `isAtOnce`, do not wait |

- **Whether meshes are cut follows from the scene**, `scene.geometry.hasMeshlets`, as `compress` does from the device, both in `SceneImport`: with a parameter of each loader a file that one of them asked for cut and another uncut was prepared and kept twice. `WorldWarmth` has none: it warms the code of a scene that takes a mesh
  as a whole.
