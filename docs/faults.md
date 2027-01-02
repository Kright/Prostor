# The picture is wrong, the frame is slow

Sound: `sound/README.md`, 9; land: `nature/README.md`, 9. `app` is a `ProstorApp`. Most is under F1, by `inspector = true`, all by code.

## 1. What there is to look with
| | It answers | How |
|---|---|---|
| **explain** | why a thing is seen or not, what covers it, how large it is in metres and pixels, which version and why, whether it casts a shadow, what its lamps give | `app.explain(car.root)`; the path of a node in the panel Scene |
| **counts** | how many objects, draws and triangles, by display, mirror, material, mesh and version, the dearest first; what is not drawn and why | `app.counts`; the panel Scene |
| **times** | ms of each pass on the CPU and the GPU | the panel Times; `app.report`; two numbers in a corner: `new AppPace(app)` |
| **views** | a number in place of the light of each pixel: section 2 | `app.view = SceneView.Overdraw`; the panel Scene, "shows" |
| **lines** | where the maps of shadows look, what is hidden behind other things: section 2 | `app.marks.lamps = true`; the panel Scene, "lines" |
| **a pixel** | its light in cd/m², how far, where in the world | `app.pixel(640, 360)` |
| **images** | any image of the frame with its numbers under the mouse; which pass has painted it | the panel Image; F2, a click on a pass |
| **the memory** | what takes it | the panel Memory; `app.scene.memory` |
| **notes of a model** | what was left out or changed | `car.notes` |
| **what the engine says** | what did not fit or cannot be, once, with the setting that changes it | the standard error, or `tell =` of `ProstorApp` |
| **Vulkan** | mistakes in passes of your own | `VulkanValidation.Core`: section 5 |

**An agent** does it from outside, by MCP, while the program runs: `app.scope(new RemoteServer(app))` and `remote.answer()` after each `draw`, or `sbt "viewer/run model.glb --remote"`; Claude Code is told of it once, `claude mcp add --scope user --transport http prostor http://127.0.0.1:21767/mcp`. `remote/README.md`.

Two keys of a game without panels:
```scala
while (app.nextFrame()) {
  if (app.input.wasPressed(GLFW_KEY_F7)) app.view = if (app.view == null) SceneView.Overdraw else null
  app.draw(app.look(pose))
  if (app.input.wasPressed(GLFW_KEY_F8)) {
    println(app.explain(app.scene.node("car/wheel_fl")))
    println(app.counts)
    println(app.report)
    println(app.pixel(640, 360).radiance)
    app.savePng(picture)
  }
}
```
- **After a `draw`, not in its body.** They wait for the GPU, 2 to 4 ms: not each frame.
- **Without a window**, for a test, a server, an agent, at the end of the line of the program: `--headless 60 --png target/pictures --every 20 --pixel 640,360 --explain car/wheel_fl --report`. Two such runs on one card are equal
  bit for bit, but for 1 of 255 in a few pixels among tens of thousands of things.
- **F12** saves the picture and its times into `pictures/`: to send with a question.

## 2. Views and lines
| `SceneView` | What a pixel tells | Colours |
|---|---|---|
| `Overdraw` | how many times it is lit: once for what is solid, once more for each marking and glass over it | 1 blue, 2 green, 4 yellow, 8 red |
| `Layers` | how many surfaces lie there, one behind another | the same |
| `Triangles` | pixels of the triangle | 1 and less red, 4 yellow, 16 green, 64 and more blue |
| `Versions` | the version drawn, 0 is the finest; that of a node which is a version is added | 0 blue, 1 cyan, 2 green, 3 yellow, 4 red |
| `Normals` | after the map, in the world | x, y, z as red, green, blue; 0.5 is 0, so a level ground is light green |
| `SunMaps` | the level of the sun's shadow that is read, 0 is the finest | 0 blue to 6 red; magenta a precise box, grey none |
| `Lamps` | lamps gone through for it, however weak: what one gives is in `explain` | 1 blue, 4 green, 12 yellow, 32 red |
| `Texels` | of the colour map a metre | 64 blue, 256 green, 1024 yellow, 4096 red; grey: no map |
| `Rays`, `RayLight` | rays traced; the light they bring. With `hasRays` | as `Overdraw`; as it is lit |

- Black is not of the scene: the sky, smoke, your passes. A mirror tells of its glass. `app.viewOpacity = 0.5` leaves the light under it.
- `app.scene.views.refusal(view)` says why a card or a scene has no such view; the panel says it too.
- A view is paid while it is on, 0.3 ms and more, and `Rays` traces all anew: read times without it.

| `app.marks` | Lines, seen through things |
|---|---|
| `sun` | squares on the ground up to which each level of the sun's shadow is read, `eyeHeight` below the eye |
| `lamps` | where the map of each lamp looks and its side in texels; **red: no map, it shines through walls** |
| `boxes` | precise boxes and the side of their maps; red: they have the common ones |
| `covered` | balls around what is not drawn, for it is behind other things |

## 3. The picture is wrong
**A thing is not there**: `explain` first. It says one of these:

| It says | Then |
|---|---|
| not loaded yet, cannot be read, removed, hidden by `show` of … | the program; a model that cannot be read is told by `car.onFailure` |
| not drawn, so many metres beyond a side; the place is not where you think | `place` is relative to the node above; metres, y up, z forwards; a file in centimetres |
| by `lod` of … it ends at …, it begins at … | `NodeLod(end = …)`, `begin` of a node above it, metres to the ball around the thing; or its `distances` with `childrenAreVersions`: another version is there: `explain` that node. "Has no distance for it": more children than distances |
| `seenIn` of … leaves out displays | the same call for another kind of view |
| all of it is behind other things | it names two of them, and tells if the thing is in or under one; `app.marks.covered`. A thing around the eye, a dome or a room, hides all else |
| leaves no pixel: it faces away, is very small | its size in metres and scale are in the first line; else the triangles are the other way round: counter-clockwise is the front; or `doubleSided = true` of a `Material` that is a sheet |
| seen, and yet it is not | it is as dark as what is behind it, or a pass of yours, a panel, smoke lies over it: `app.pixel` there |

| What is seen | Look at | What it is most often |
|---|---|---|
| **All is black** | `app.isWorldReady`, `app.pixel` | shaders are still made; or the exposure is that of noon: an `AppEye`, `engine/README.md`, 5 |
| **Burnt out: lit things by night, by day a street from a cabin; clouds** | `app.pixel` | used to the dark: `eye.leastNits`, `brightBias`; clouds: `highlightsFrom`: `engine/README.md`, 5 |
| White for seconds after a cut | | `eye.jump()` in its turn |
| **A lamp, a screen does not glow** | `app.pixel` | `emission` is in cd/m²: 1 is black by day, a lantern has thousands |
| A lamp gives no light | `app.marks.lamps`, `Lamps` | no line: its model is still read, `lamp.isThere`, its node is hidden, or `factor` is 0; a line that looks elsewhere: a lamp shines along +z of its node; `reach` is too short |
| **Magenta**, a box | `explain` | it stands for a model that is still read or could not be |
| **Magenta**, pixels that spread by glare | the panel Image, F2 | infinity or no number, of a `MaterialType` or a pass of yours: a division by 0, the root or a power of what is below 0 |
| **The model is another than in its editor** | `car.notes` | what the file has and the engine has not |
| Lit from below or from aside; seams | `Normals` | a normal map with −Y up, or without tangents that fit; ours have +Y up. Colours that jump inside a smooth surface: normals of the mesh |
| Too pale or too dark a map | the file | maps of colour are sRGB, all others linear; `baseColor` is linear: 0.2 is a middle grey |
| A blurred or a grainy surface | `Texels` | too few texels a metre, or more than are ever seen; `uv` of the material |
| Things change their form as they come near | `Versions` | `lodPixels` and `lodBand` of the settings, `NodeLod(detail = 4)`; with one sample a pixel they always change at once. Trees of your own: `PlantsEye`, `nature/README.md`, 6 |
| **Two surfaces flicker through each other** | `Layers` | they lie in one plane: `MaterialState.Marking` for what lies on another |
| Glass or smoke in the wrong order | `explain`: Blended | whole things are sorted: a pane is a mesh of its own |
| **No shadow at all** | `explain`, the last line of each part | what is blended or is glass casts none; `castsShadow`, `shinesThrough`; the lens of a lamp casts none |
| The shadow goes or changes with the distance | `explain` of the far version, its last line | `seenIn` leaves shadows out for one of the versions; or a map still has that of before |
| Black specks by a lamp that shines along the ground | the same with `lamps = null` | relief of a normal map that leans away: `evenNormal` of a surface of yours, `scene/README.md` |
| No shadow of a lamp, light through a wall | `app.marks.lamps`: red | `lamps.megabytes` of `app.settings.light`; the engine has said how many would do |
| Coarse shadows, or a line where they get coarser | `SunMaps`, `app.marks.sun` | `side`, `nearest`, `ratio` of `SunShadows`; for a cabin `app.lights.precise` |
| Stripes on what is lit; light at the foot of a wall | | `ShadowBias`, `light/README.md`, 4 |
| A thin post has a pale shadow | | the same: under 4 texels |
| **Pale in a small mirror or in lacquer** | `explain`; right with `rays.perPixel` 0 | rays see the `Material` beside your `MaterialType`: `raytracing/README.md` |
| **A mirror shows the sky alone** | `Rays`; `app.counts`, "the mirror …" | `scene.mirrors.isOn`; paint needs a `RayMaterial` and `hasRays`; meant if rougher than 0.4, or `rays.pending` > 0 |
| **A polished door mirrors an even grey** in place of grass and road | with `GroundLook(isSeenByRays = true)` | the ground of `prostor-nature` is not met by rays unless it is asked for: `nature/README.md`, 4 |
| What sways or bends is cut off at the edge of the picture | | `reach` of its `VertexMovement` is too short |
| A change of settings or of a shader is not seen | `app.settingsFailure`, `app.shadersFailure` | why it was given up |
| A piece of GLSL of yours does nothing | `app.report`, its end | "not in any shader by now" |

## 4. The frame is slow
**First: whose time is it?** `new AppPace(app)` or the panel Times. The larger of GPU and CPU bounds the frames, not their sum. If both are far below that of a frame, it waits for the display: `vsync`, `rateLimit`.
Measure where it is slow, without a view, at one size of the window.

**The GPU**: the pass that takes the most, and what to open for it. What to give up in one step: `AppQuality.Light`, `engine/README.md`, 6.

| Rows of `app.report` | Look at | What helps |
|---|---|---|
| `main/color_over_depth`, `main/kept`: light, glass | `Overdraw` yellow or red | fewer panes and markings over each other; cut large ones into parts |
| the same | `Lamps` yellow or red | a shorter `reach`, beams that end where they do in life |
| the same | all is blue | pixels: `scale`, `samples`, `scene/DESIGN.md`, 9 |
| `main/depth_only`, and light too | `Triangles` red; `app.counts`, the first meshes | coarser versions: `lodPixels`, `NodeLod(detail = 0.5)`, `NodeLod(end = 150)` for grass. A large mesh with "its only version" was not made coarser: `car.notes`, `import/README.md` |
| the same | `Layers` red | crowns and grass: fewer sheets one behind another, coarser versions far away; `skipsCovered` of the settings on |
| `shadows`, `cull shadows` | the panel Scene, "maps of shadows drawn anew" | what sways without need: `movesShadow = false`; `levels`, `side` |
| `shadows/sun …` in every frame, though nothing moves | the heights of what casts | the higher all is, the shorter are the steps of the sun: a thing far above or below the rest, hidden there perhaps. `scene.show(node, isShown = false)`, or a scale below a millimetre |
| `lamps/maps` | the same | maps are drawn anew where something moves: `lamp.castsShadow = false` for the small ones; `texelsAFrame` |
| `mirrors` | `app.counts`, "the mirror …" | `scene.mirrors.scale`, `fade` |
| `rays` and light | `Rays`, `RayLight`: many in the one, black in the other | mark fewer materials, `turns = 1`; not for the Steam Deck |
| `smoke` | the panel Smoke | `texel`, `lamps`, `smoke/README.md` |
| a pass of yours | its own row; `list.scope("name")` parts it | |

**The CPU** has the same rows. What is not in them is the loop of the program: physics, objects made each frame; a profiler of Java finds it.
- `changes` is what moved or came: what stands costs nothing, a move to the same place is none. A forest is one `add` with places, not ten thousand.
- `app.counts`: draws are by mesh, version and material. The same `Mesh` object for equal things, one material for many.

**A single long frame** among quick ones:

| When | What it is |
|---|---|
| the engine has said "no turn of its loop for …" | something long in the loop: it names the line; `app.work`. `app.watch.longest` is the longest so far |
| it has said "there is no room on the card" | images and meshes are read over the bus, all frames are slow: the panel Memory; `sceneLimits`, smaller images |
| a model comes | a buffer of the scene has grown: `sceneLimits = SceneLimits.ofCard()`, `scene/README.md`, 7 |
| something is drawn for the first time | a pipeline of your pass is compiled: ask for it while loading, `app.work` |
| a material first becomes glass, a cut-out, a marking or thin | its shaders are compiled, `tell` says so: `scene.prepare(materials)` while loading, `ShaderCompiling.Beforehand` |
| the first lamp is lit | 0.12 to 0.16 s: have one lit while loading |
| now and then, without a cause | the collector of Java: is it started by the line of `README.md`, with `-XX:+UseZGC`? With it: `-Xlog:gc` says "Allocation Stall (main)" where the loop waited for memory: a larger `-Xmx`, or fewer large arrays; files go by `FileMemory.read(path)` |

## 5. Passes of your own
- `validation = VulkanValidation.Core` checks the rules of Vulkan and the barriers; what it finds is thrown with the name of the pass. It wants the layer of the Vulkan SDK, says if it is old
  and finds less, and is slow: for tests, not players. `VulkanValidation.GpuAssisted` finds an address out of bounds inside a shader too, slower yet.
- **F2** draws the graph of the frame: which pass has written the image, what it read. A pass that is not there was not called; one after the tone is not in the light.
- What a pass reads by an address nobody can guess: tell it by `list.reads(buffer)`, `vulkan/README.md`.
- Two runs of one program without a window differ: something goes by the clock of the computer or a thread; `app.dt` and `app.work` do not.
