# prostor-engine

The short way for a game: `ProstorApp` joins window, input, time, displays, the scene with its models, sky and picture, and runs without a window. The loop is yours.
What there is: `docs/wishes.md`; a frame by hand: `DESIGN.md`. Names are in `me.kright.prostor.engine` and its packages `camera`, `handle`, `panel`, `layout`.

## 1. A program
The shortest and the options of Java: the main `README.md`. This one has its own pass:
```scala
@main def spheres(options: String*): Unit = {
  Using.resource(new ProstorApp("Spheres", 1280, 720, HeadlessRun.of(options), inspector = true))(playSpheres)
}

def playSpheres(app: ProstorApp): Unit = {
  import app.given  // the device
  val pass = app.scope(new SpherePass(app.glsl, app.environment))
  val camera = new FlyingCamera(Pga3dPoint(0, 2, -8))
  val ball = new BouncingBall(startHeight = 3)
  val physics = new FixedStep(1.0 / 240)

  while (app.nextFrame()) {
    camera.fly(app.input, app.dt)
    physics.advance(app.dt)(ball.step(physics.step))
    val viewpoint = app.look(camera.pose, fovY = 1.0)
    app.draw(viewpoint) { list =>
      pass.draw(list, viewpoint, app.picture, ball.spheres(physics.share))
    }
  }
}
```
**Without a window**: `sbt "spheres --headless 60 --png target/pictures --every 20 --pixel 640,360 --report"`: three png, light, times. **A wrong picture, a slow frame**: `docs/faults.md`. Own options: `HeadlessRun.split(options)`.

**A test of a game** is this over `new ProstorApp("test", 640, 360, new HeadlessRun(frames = 60))`; then `app.pixel(x, y)`, `app.savePng(file)`, `app.report`. Two runs are equal bit for bit. Keys by a script:
`script = (frame, input) => input.keys.set(GLFW_KEY_W, isDown = frame > 10)`.
- **With windows and menus**, unseen: `hasDesktop = false` for the run, with focus, clipboard, monitor. Input: callbacks of `app.window.nn.handle`. Time is real, only `rateLimit` holds it back.
- **Pixels to compare**: `app.shownPixels(hasOverlay = false)`, no panels or text, as large as the last picture was; `await()`, or `ready` later: r, g, b, an idle byte, rows from the top, sRGB, until `close()`.
- **Their light**: `app.hdrPixels()`; `radiance(x, y)`, cd/m², or half floats times `nitsOfOne`; `exposure`.

## 2. The loop
```scala signatures
app.nextFrame(): Boolean                // waits, reads the input, tells the time; false when the window is closed
app.dt; app.time; app.frameNumber       // seconds
app.look(pose, fovY = 1.0, zoom = 1.0): Viewpoint  // pose: a motor, z forwards, y up
app.draw(viewpoint)(body)               // once a turn; without a body the scene alone
new FixedStep(step, longest = 0.25)     // physics.advance(app.dt)(…), then `share` of the next step
new SteppedPose(start)                  // step(pose), at(physics.share): between the last two
new FlyingCamera(position, yaw = 0, pitch = 0, speed = 10, holdsMouse = false)
app.input.isDown(key); app.input.wasPressed(key); app.input.axis(plus, minus)  // names of keys are GLFW's; dx, dy, wheel, typed, controllers
app.input.pad.isDown(button); app.input.pad.wasPressed(button); app.input.pad.axis(index); app.input.pad.trigger(index)  // the first gamepad, GLFW_GAMEPAD_…; hold(buttons, axes) in a test
app.scope: CloseableScope               // app.scope(resource): closed with the app, before its device
```
- **`dt` is for motion**, whole periods of the display, 0.1 s at most: a stall is lost.
- **Trap: a `nextFrame` after a turn without `draw` is refused.** A minimized window calls no body. The app is for the thread of the loop.
- **The mouse**: `FlyingCamera` turns by the right button, with `holdsMouse = true` without, `camera.turn(app.input)` only turns. Esc frees the pointer, a click takes it: say so when `camera.hasMouse` is false.
  `app.input.needsPointer = true` after `nextFrame` frees it for a menu.
- **Behind a car**, turned by the mouse, nearer by the wheel: `chase = new ChaseCamera(nearest = 3, usual = 5, farthest = 40)`, each turn `chase.turn(app.input, app.dt)`,
  `chase.flying.position = chase.behind(target, lift = 0.2)`, then `app.look(chase.flying.pose)`.
- **Nothing long in the loop**, after 5 s the system offers to end it: `app.work`, 3.

**Over the picture**, for the next `draw`:
- `app.text.line("3 of 10", y = 0.1)` (`text/README.md`), `app.lines.add(from, to, LineColor.red)`; `app.onDisplay(viewpoint, point)`: where a point of the world is, null behind the viewer.
- `app.pick(app.input.x, app.input.y)`: what the mouse is on (`scene/README.md`, 6).
- `app.view = SceneView.Overdraw`: numbers in place of the light, null for the light. `app.marks`: what the engine has decided. `docs/faults.md`, 2.
- `app.floorGrid.isShown = true`: lines at each metre.
- `val pace = new AppPace(app)`, `pace.draw()` each turn: `120 fps   GPU 3.4 ms`.
- `panels = true`: `ImGui` between `nextFrame` and `draw`; what panels take `app.input` lacks. **Trap: without it that is an `UnsatisfiedLinkError`.**
  `isOpen = menuPad.turn(isOpen)` before your menu leads it by a gamepad, with `val menuPad = new MenuPad(app.input.pad)`: Start opens it, the cross goes, A takes.
- **`inspector = true`**: F1 panels (times, memory, settings, scene, sky, any image), F2 the graph of the frame, F11 full screen, then three monitors, F12 a png in `pictures/`. From a menu: `app.inspecting.nn.show(AppPanel.Sky)`, `savePicture()`;
  more: `inspector/README.md`.

**A camera round a point**, by mouse and keys as in Blender:
```scala
val camera = new OrbitCamera(OrbitView(target = Pga3dPoint(0, 1, 0), distance = 8))
camera.all = () => car.root.box()  // for Home; `chosen` for `.` of the numpad
while (app.nextFrame()) {
  camera.follow(app.input, app.dt, app.height)
  app.draw(app.look(camera))
}
```
- The middle button goes round, Shift: aside; the wheel nearer. Numpad 1, 3, 7: front, right, top, Ctrl: opposite; 5: `isOrthographic`. Shift+~ flies, Esc returns.
- A laptop: `emulatesMiddleButton`, Alt and left; `emulatesNumpad`, digits. `camera.glideTo(view)`; at once: `camera.view = view`.
- `new OrbitAxes(app, camera)`, axes in the corner: `follow()` after the camera, `draw()` before `app.draw`; `panels = true`.

**Moving a thing**, example `handles`:
```scala
if (handles.follow(thing.places(0), viewpoint, app.input)) app.scene.move(thing, handles.place)
if (handles.isDone) undo.push((node = thing, place = handles.before))
handles.draw(app.lines, viewpoint)  // handles = new PlaceHandles
```
- The left button takes what is lit, `handles.handle`; null: a click is yours. Ctrl: by `PlaceSteps(metres = 1, turn = Math.PI / 36, scale = 0.1)`, Shift a tenth of the way; Esc gives back.
- **`byKeys = true`**: G, R, S move, turn, scale. Then X, Y, Z: an axis, twice: of the thing, with Shift: all but it; digits: so much. A click keeps.
- **Several**: `follow` their `PlaceHandles.middle(places)`; each goes to `handles.carried(from)`.
- Sides that are pulled, the cone of a lamp, keys of yours: `DESIGN.md`, 4.
- `ofThing = true`: its axes; `turns = false`: no rings.

## 3. The scene and its models
```scala
val car = app.load(Path.of("car.glb"))
val panel = new LoadingPanel(app)  // with `panels = true`
while (app.nextFrame()) {
  if (!app.loading.isGoingOn) physics.advance(app.dt)(state.step()) // the world begins when it is there
  app.scene.move(car.root, state.pose)  // a magenta box until it is there
  car.turn("wheel_fl", yaw = state.steer, forwards = state.rolled) // nothing until it is there
  car.bend(state.bones)  // meshes with bones: scene/README.md, 5
  panel.draw(isAlone = true)  // black with a bar while anything is made
  app.draw(app.look(state.head))  // { list => … } after it draws passes of one's own
}
```
```scala signatures
app.load(file, places): LoadedModel     // a forest: `app.scene.move(trees.root, 7, pose)` moves one; or one `Placement`
app.load(source, places = atZero)       // by your code, once: import/README.md
app.build(name, places = atZero)(make)  // a `Model` of yours
app.work(name)(make): LoopWork[T]       // long work: `isDone`, `result`, null before
app.loading: LoadingProgress            // done, total, share, name
car.isLoaded; car.node(path); car.model  // null before; `car.notes`: what was ignored in the file
car.onFailure(take)                     // else the next `nextFrame` throws a `ModelException`
app.lights.add(lamp, node, name = null, …)  // `car.root, "lamp_left"`: light/README.md
```
- **`car.root` is there at once**: place, hide, move it. Closed by `car.close()`, **not by `scene.remove`**, or with the app.
- **Order of `draw`**: shadows, smoke, rays, mirrors, opaque, your body, glass. Yours writes into `app.picture.kept`; ask for it and its pipeline in the body.
- **The sun casts shadows**, 96 MB; none: `sun = null` of `app.settings.light`.
- **Two loads of a file are two models**; for many give `places`. Prepared once, into `~/.cache/prostor`: `cache = null`, `cacheBytes`; images over 4 GB: `maxImageBytes`; beforehand: `import/README.md`.
- **Work must not change the scene**, looks at `Thread.interrupted`.
- **Before `app.isWorldReady` a frame is black**: 2 s.
- **`compiling = ShaderCompiling.WhenNeeded`**, the default: a model's shaders are made as it loads; the first `scene.change` into glass, a cut-out, a marking or a thin thing halts the loop, up to 2 s; `tell` says so.
  `Beforehand`: no halt, but seven own types, three with rays, take 15 s once in place of 7. Or some: `app.prepare(settings)`, `scene.prepare(materials)` in an `app.work`. `needs = VulkanNeeds(pipelineFolder = path)` keeps them in a file.
- `ProstorApp`: `readers = ArraySeq(boxes)`, formats of your own (`loading/README.md`); `placeholder = null`, no box; `types = ArraySeq(wetRoad)`, own materials; `hasRays = true`, a `RayMaterial(m)` mirrors the world (`raytracing/README.md`); `hasMeshlets = true`, dense meshes near the eye (`docs/meshlets.md`).

**A yard from a file**: `val yard = app.stand(Layout.read(Path.of("yard.jsonl")))`, `yard.show(next)`: `scenefile/README.md`.

**A world larger than the memory**: a list of parts, some hundred bytes each; they come and go, finer near the viewer:
```scala
val app = new ProstorApp("Drive", 7680, 1440, sceneLimits = SceneLimits.ofCard())   // half of what the card has free
val world = app.world
for (tile <- tiles) world.add(WorldPart(tile.name, tile.box, PartFile(tile.file, tile.place), PartFile(post, tile.posts)))
while (app.nextFrame()) {
  val viewpoint = app.look(state.head, displays).copy(forecast = state.velocity)   // m/s
  world.follow(viewpoint)   // what has come stands in the scene
  for (part <- world.arrived; posts <- part.nodesOf(post)) app.lights.add(lamp, posts, "lens")   // they go with their nodes
  app.draw(viewpoint)
}
```
`PartModel(place)(make)`: a part made by the program; `world.left`: what has gone; `world.isSettled`: for a loading screen. Ask for it before the loop. `LeveledModel`, how fine: `loading/README.md`.

## 4. Displays and windows
```scala signatures
app.look(pose, displays)                // any `Displays`: view/README.md
app.look(pose, rig)                     // `app.rig`: the world in its true size, for a cockpit
app.addWindow(width, height); app.removeWindow(window)  // after `draw`
window.isCloseAsked; window.keepOpen()  // for a turn, of `app.windows`
```
- **A window opens larger by the scale of its desktop**: `app.width`. Without one sizes are pixels.
- **One exposure for all displays**; a window is cut into equal columns.
- **Three monitors in a row**, F11 twice or `app.monitors.spread = WindowSpread.Three`: `look(pose, fovY)` has three displays then; `refusal`: why there are none. Menus go to `middleDisplay`, as text does.
- **The player's screen**, `AppPanel.Monitors`: the field of view, how monitors stand. An angle told there replaces `fovY`, `zoom` is of it: `monitors/README.md`.
- **The cross of the first window ends the loop**, unless `keepOpen()`; another hides till `window.nn.show()`.
- **A second view** is a `DisplayCanvas`: `DESIGN.md`, 4.

## 5. The sky, the light, the eye
- **By default** `ClearNoon()`, with the exposure of noon. `val eye = new AppEye(app)`, with `eye.follow()` in each turn, is glare and an exposure by the light; `eye.jump()` in the turn of a cut, else a sunset after a night is white.
- **A real sky** is an argument, `environment = new EarthSky(Heavens.over(latitude = 0.97, dayOfYear = 172, solarHour = 17), clouds = Clouds())`, x east, z south; `sky.advance(app.dt)`: clouds move, stars twinkle. `stars = BrightStars.load()` of `prostor-stars`; `new EarthSky(new SkyClock(…, pace = 60))`: the hour goes on.
- **`app.settings.eye`**: `leastNits` for a night of stars or lanterns; `brightBias = 1` for a sunny road seen from a dark cabin; `highlightsFrom = 0.3` for greyer clouds: `DESIGN.md`, 5.

## 6. Settings of a player
```scala
val file = new SettingsFile(path)
Using.resource(new ProstorApp("Drive", 1280, 720, startWith = _.nearest(file.saved))) { app =>
  while (app.nextFrame()) {
    if (app.input.wasPressed(GLFW_KEY_M)) app.settings = app.settings.copy(samples = if (app.settings.samples == 1) 4 else 1)
    app.draw(app.look(pose))
  }
  file.save(app.settings)
}
```
- **`SettingsFile`** has what differs from `usual`; a bad one stops nothing, `refusal` tells; a number out of its range is mended. Not for runs without a window.
- **A change is made beside the frames and taken whole by a `nextFrame`**. What the card cannot do, `app.limits`, is refused by name; `app.settingsFailure`: why one was given up, for memory.
- **`AppQuality.Light`, `Usual`, `Finest`**: `app.settings = app.limits.nearest(AppQuality.Light.of(app.settings))`. `SettingsPanel(app)`, in F1, shows all.
- **All fields, what each costs: `DESIGN.md`, 8.** `eye` and `hidesBands` need an `AppEye`.
- **`variableRate = true`** with `vsync` for VRR, G-SYNC, FreeSync alone: on a fixed screen frames stand twice.
- **HDR**: `app.settings.withScreen(window.display, Screen(VulkanSignal.Hdr10, white = 200, peak = 1000))`; `window.refusal`: why not; `tone/README.md`.

## 7. Shaders of your own
Any piece of the shaders gives way to a text of yours: `shaders = ArraySeq(new GlslReplacement("lit", text))` of `ProstorApp`, and while it runs `app.changeShaders(…)`. `EngineGlsl.pieces` names them.
Begin from `EngineGlsl("lit").text`; example: `DESIGN.md`, 9; rules: `glsl/README.md`.
