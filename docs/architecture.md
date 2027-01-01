# Architecture

The design the code follows: when the two differ, one of them is a bug. Why it is so:
`decisions.md`. The editor: `editor.md`; large worlds, and what of them is built: `worlds.md`, 9.

## What must come out

1. An agent that has read one page writes a small game: loads models, moves them, sets a viewpoint, gets a good picture.
2. A programmer takes only the parts they want (the wrapper alone, the glare alone) and builds another renderer of them.
3. The same engine serves a car simulator on three monitors, a flight simulator, an editor and a viewer, so nothing of any one
   of them is inside.

Every design question is checked against these three.

## Modules

sbt, `me.kright` % `prostor-<name>`, packages `me.kright.prostor.<name>` (`importer` for `prostor-import`: `import` is a word of Scala), MIT, JVM 25. Built by Scala 3.9, for it is the LTS: a program on 3.9 or newer can use it, so the version goes up only to the next LTS.

| Module | What it is | Stands on |
|---|---|---|
| `prostor-remote` | optional: an agent asks a running program what it draws and why, by MCP over localhost | `engine` |
| `prostor-acoustics` | optional: a head for `prostor-sound`, so that headphones tell ahead from behind and above from below, and walls that hide sounds and echo, by Steam Audio. No Vulkan, no scene | `sound`, `model`, `natives`, `acoustics-natives-linux`, `acoustics-natives-windows` |
| `prostor-acoustics-natives-linux`, `prostor-acoustics-natives-windows` | our build of Steam Audio, a file each and no code, as that of libktx | nothing |
| `prostor-scenery` | experimental: draws any region, streets, houses, trees, traffic and lamps at night, and the land around it | `engine`, `nature`, `region` |
| `prostor-osm` | experimental: a real place of OpenStreetMap as a region. No Vulkan | `model`, `region`, JTS |
| `prostor-region` | experimental: a piece of land with all that stands on it, as plain data. No Vulkan | `model`, JTS |
| `prostor-nature` | optional: land as a function of a place, its ground drawn to the horizon, kinds of ground, roads, grass, woods, stones and water | `engine` |
| `prostor-engine` | the short way for a game: windows, loop, time, input, displays, a run without a window, the scene, its lamps and shadows, a sky | all below but `tracks`, `sound`, `voices` and `stars` |
| `prostor-monitors` | three monitors in a row: which of a desk they are, a window over them, how they stand before a player and what is seen through each; the panel to tell it. Without `engine` too | `view`, `glfw` |
| `prostor-loading` | models and worlds that come into a scene beside a loop: a model as fine as is needed, a world larger than the memory, a world made by a function around the eye | `scene`, `import`, `gltf` |
| `prostor-scenefile` | what stands where: an immutable value and its file, a line of JSON a thing, with undo. No Vulkan | `model` |
| `prostor-light` | shadows of the sun, lamps with shadows, far lamps, precise boxes | `scene` |
| `prostor-scene` | retained scene: objects, materials, culling, LOD, mirrors; an opening for the light | `view`, `model` |
| `prostor-tracks` | optional: tracks of tyres on the ground of a scene | `scene` |
| `prostor-sound` | optional: things that sound at their places, with Doppler and air, computed voices, music, buses, and the sound card. Nothing of ours needs it. No Vulkan, no scene | `natives`, LWJGL, KrightGameTools |
| `prostor-voices` | optional: engines, gears, tyres, propellers and the wind for `prostor-sound`, computed by numbers that a game sets, in a running program too | `sound` |
| `prostor-stars` | optional: the stars of the real sky and the face of the moon as plain data, for `prostor-sky` or anybody | `sky` |
| `prostor-sky` | atmosphere, sun, moon, clouds far and near; where they, the planets and the stars stand by place and time; one source of an `Environment` | `view` |
| `prostor-smoke` | smoke, dust and steam from sources, as a part of the air of another `Environment` | `view` |
| `prostor-tone` | how an eye sees any HDR picture: a meter, its getting used to the light, glare, tone; a picture with what each window shows of it, `DisplayCanvas`; mips of a picture drawn this frame | `view` |
| `prostor-view` | what the bricks agree on: units of light, `Viewpoint`, `Camera`, `ViewGroup`, `HdrPicture` with its scale, `Environment`, lines in the world, the GLSL of them | `glsl` |
| `prostor-vulkan` | device, memory, command lists, bindless table, frames, windows, the record of a frame | `natives`, LWJGL, KrightGameTools |
| `prostor-natives` | the native libraries of LWJGL: where they are unpacked, what is said when one is missing | LWJGL |
| `prostor-model` | meshes, standard materials, images, LODs, node trees as plain data. No Vulkan, no sound | pga3d |
| `prostor-import` | model in, prepared model out: LODs, tangents, mips, block compression; the native tools live here | `model`, `natives`, `ktx-natives-linux`, `ktx-natives-windows` |
| `prostor-ktx-natives-linux`, `prostor-ktx-natives-windows` | our build of libktx for the Java classes of LWJGL, a file each and no code, so no `_3` in the name; built beforehand, in git | nothing |
| `prostor-gltf` | glTF files into `prostor-model` | `model` |
| `prostor-glfw`, `prostor-glsl` | a window with its input; texts of GLSL that are put together, replaced and made into SPIR-V | `vulkan` |
| `prostor-text` | lines of text over a finished picture, each on one display, with a font | `view`, `natives` |
| `prostor-inspector` | in panels: the times of a frame, the memory by its owners, any image of the frame, the graph of its passes | `vulkan`, `imgui` |
| `prostor-imgui` | panels of Dear ImGui over a finished picture | `vulkan`, `glfw` |
| `prostor-raytracing` | optional: mirror-like reflections | `scene` |
| the programs in `examples`; `bench` | not published; `bench` tells what a change does to pictures and times | |

- **What is published is the engine alone, the modules of this table**, and `PublishedModulesSuite` has their list: what is in a public repository cannot be taken back. No pom names a library of tests, no jar has them; `tools/check-release` looks through a release before it goes. Beside it a release on GitHub has demos to download, with a Java: `tools/demos`.
- **Versions**: `0.1.1` is one that `0.1.0` may be replaced by, `0.2.0` is not (`versionScheme`, early-semver). sbt stops a program whose libraries want both.
- `scene`, `sky` and `tone` are siblings: none needs another, `engine` joins them. A scene indoors carries no atmosphere.
- `Environment` is what a scene asks of a sky: radiance by direction, ambient light, directional lights, the air at a distance as a
  GLSL function with its data. The atmosphere, a picture from a file and plain black are three sources of it.
- Smoke is an `Environment` around another one, so whatever asks for the air sees it: opaque things, glass, the sky, far lamps.
- An environment names the one `below` it, and whoever draws the frame has an `EnvironmentStack` of them all: each gets the exposure, the lamps and the moment for its stars there. So the app knows none by class, and one of a
  program between them loses nothing.
- `prostor-model` lets sound and picture share a world without knowing each other. The engine itself has no sound: `prostor-sound` is beside it, `prostor-acoustics` and `prostor-voices` upon that.
- A module has three folders of code: `<module>/src/main`; `<module>/src/test`, its suites; `<module>/src/testkit`, what its suites share with those of other modules
  (test cameras and scenes, suites with a device to inherit from). A module that stands on it takes `test->testkit`, or `testkit->testkit` for helpers of its own; nobody takes `test->test`,
  for then its compiler waits for all the suites below. No suite is run from `<module>/src/testkit`. `project/TestKitPlugin.scala` makes it.
- **A program lies in a folder of `examples`**, a project of that name with its `src`, one main class and a `README.md` if there is much to say, so `sbt islands/run` starts it, and who copies the folder has all of it but what its line `dependsOn` names.
  Parts of them are projects without a program: `town` is the one that `drift` goes through; `sounds` has what `drift` and `islands` share of their sound and its rows in a menu; `street` has houses, trees and lanterns that `bench` draws, and in its `testkit` what only `bench` and suites use, a car made in code and a street that repeats. Programs of a file or two are together in `small`, each with a command of its own, `sbt hello`. The editor is
  there too; a program that gives it readers of its own formats takes it from a clone (`examples/editor/README.md`, 5). No module of the engine stands on one of them; `bench` does on those it draws. Their packages are those of the folders, `me.kright.prostor.examples.drift`, but for `small`, `me.kright.prostor.examples`, and the editor, `me.kright.prostor.editor`.
- A theme becomes a module when somebody would take it alone or when it brings a dependency; otherwise it is a package. `engine` has `camera`, `handle` (what moves things by the mouse), `panel` and `layout` (what stands where) beside the app, its settings, input and clock in `engine` itself. Suites lie in the package of the module.
- **`region`, `osm` and `scenery` are experimental modules**: published as the others, and their calls may still change. `region`, upon `model` and JTS, without Vulkan, is a piece of land with all that stands on it as plain data, out of lists of a program or of a map, and what follows from it: bodies of houses, the ground in pieces and its triangles, bridges, paint, who drives where. `osm`, upon `region`, reads a real place from OpenStreetMap: it alone reads tags of a map. `scenery`, upon `engine`, `nature` and `region`, draws any region, with the land around it; it knows no `osm`.
  `examples/city` is a program upon them. `WorldCell` and `CellRange`, squares of the ground, are in `model`.
- Weighed and left: `scene`, `light` and `vulkan` are large and have one role each; the small modules pay for themselves; shadows without a `Scene`.
- **In the other modules what a program holds, gives to a call or gets from one lies in the package of the module itself.** The packages below it are themes of how it is made: `private[scene]` and the like, or, where a module
  beside reads them, as `raytracing` does the buffers of `scene`, named in its `DESIGN.md`.

## What a game looks like

`engine/README.md`; `examples/README.md` has whole ones.

```scala
@main def drive(options: String*): Unit = {
  Using.resource(new ProstorApp("Drive", 1600, 900, HeadlessRun.of(options)))(play)
}

def play(app: ProstorApp): Unit = {
  app.load(Path.of("track.glb"))
  val car = app.load(Path.of("car.glb"))                          // a magenta box until it is there
  val physics = new FixedStep(1.0 / 240)
  val state = new CarState
  val eye = new AppEye(app)                                       // glare, day and night, an exposure that comes to the light

  while (app.nextFrame()) {                                       // waits, then input and time
    eye.follow()
    physics.advance(app.dt)(state.step(app.input, physics.step))
    app.scene.move(car.root, state.pose.at(physics.share))
    app.draw(app.look(state.head, displays))                      // { list => … } after it draws passes of one's own
  }
}
```

One level lower the same frame is written by hand; the loop, the window and the order of steps are the caller's:

```scala
frames.await()                                                   // the wait for the GPU, before input is read
val viewpoint = displays.viewpoint(head(readInput()), canvas.areas)
picture.exposure = eye.follow(meter.poll(), dt)                  // fixed before anything is recorded
lights.update()                                                  // lamps go with their nodes, lenses glow as they do
skies.expose(1 / picture.exposure)                               // an EnvironmentStack: the sky and what is in its air
frames.frame { list =>
  val seen = scene.select(list, viewpoint)                       // changes go up; LOD and origin, once for this viewpoint
  val light = lights.draw(list, seen, maps)                      // plans the maps of the sun and lamps, culls and draws them, lays the grid
  skies.drawLit(list, light.address)                             // smoke in the light of the lamps
  scene.mirrors.draw(list, seen, picture, light)()               // borrows the picture before the displays need it
  val draws = scene.prepass(list, seen, picture)                 // culls each display, in two phases if asked, and draws depth
  scene.opaque(list, draws, light)
  lights.drawFar(list, draws)                                    // lamps smaller than a pixel
  skies.drawFar(list, draws.selection.sky, draws.selection.viewpoint.origin, draws.groups, picture)   // stars
  myOwnPass(list, draws, picture)
  scene.blended(list, draws, light)                              // glass, over all of that
  picture.resolve(list)
  tone.prepare(list, viewpoint, picture)                         // the glare of the eye
  meter.measure(list, viewpoint, picture)                        // with that glare
  tone.draw(list, picture, shown)
  windows.foreach(list.show(shown, _))
}
```

`ProstorApp` is written only with what the second listing uses, so there is no hidden second way.

## Layers

Begin with the first, go down only where it does not do; what is above goes on working beside it (decision 25b).

| Layer | What is one's own | One step down |
|---|---|---|
| `ProstorApp`, `app.load`, `AppEye` | the loop, the arguments | the body of `app.draw` |
| passes and materials | passes in the body of `draw`, a `MaterialType`, a `LodRule`, an `Environment`, a `Tone` set to `app.canvas.tone`; what is not made or asked for is not there and costs nothing | `shaders =`: a text in place of a piece of the engine, `engine/README.md`, 7 |
| the steps of the scene | a `new Scene(app.glsl, …)` instead of `app.scene`: `select`, `prepass`, `opaque`, `blended` are called in the body of `draw`, with passes between them | the frame by hand, `SpheresByHand` in `examples/small` |
| the frame by hand | the window, the waits, the order of all passes | `prostor-vulkan`: programs, lists, the handles of Vulkan themselves |

`AppLayersSuite` goes down these steps and gets the same picture.

## For agents

- `README.md` of a module is for who uses it: calls with defaults, prices, traps, examples that a test compiles and runs. `DESIGN.md` beside it is for who changes it. `AGENTS.md` at the root: 80 lines at most.
- Errors are part of the API: they name the object by its label and say what to do.
- **As plain Scala**: a picture of any stage by name, the numbers of a pixel, times of passes, "why is this object not
  drawn", and a run without a window, with a fixed step of time, into files. The same of a program that runs, by MCP
  over localhost: `prostor-remote`, which the program speaks itself. No door until a program makes one.
- **The acceptance test of the engine**: after each large piece a fresh agent, given only the public docs, writes a small program. What it
  stumbles over is a defect of the engine or of its docs.
