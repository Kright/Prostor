# prostor-engine: how it is made

For who changes the module; how to use it is in `README.md`. `ProstorApp` is written with the classes below and no others, so whoever outgrows it copies the frame of section 2.

## 1. Classes
In packages by theme: `engine.camera` has `FlyingCamera`, `ChaseCamera` and all `Orbit…`, `engine.handle` all `Handle…` and `Place…`, `engine.panel` all `…Panel`, `PanelPlace`, `PanelChoice`, `PanelSlider` and `SunReach`, `engine.layout` all `Standing…`, `ShapeGrid` and `LayoutDifference`; the rest is in `engine`.
Not modules: nobody has asked for the cameras or the handles alone.

| Class | Role |
|---|---|
| `ProstorApp` | joins all below |
| `FrameClock`, `FrameLimit`, `FixedStep`, `SteppedPose` | the time of a frame; the shortest a frame may take; steps of one length; a pose between two of them. No device |
| `AppMonitors`, `MonitorsPanel` | the monitors of the first window: how far it goes over them, the numbers of the player in the settings; the panel of both and of the field of view, with rings and lines |
| `PlaceHandles`, `PlaceHandle`, `PlaceSteps`, `PlaceMotion` | arrows, squares, rings, a cube and the balls of sides that move, turn, scale and stretch a thing by the mouse; one of them; what Ctrl goes by; what G, R and S begin. `HandleShapes` draws and hits them, `HandleDrag` reckons the place, `HandleView` is a display as the mouse has it, `HandleAxes` whose axes. `PlaceKeys` makes a `HandleDrag` of G, R, S and what is typed, `PlaceText` a line of it, `FineMouse` is the mouse with Shift. No device |
| `FrameInput`, `FlyingCamera`, `ChaseCamera`, `MouseHold` | what the user does in this frame; a camera flown by it; the look of who goes behind something, which only turns and nears; the mouse kept for a game. `ButtonTaken` is a click that somebody has answered to. No device |
| `OrbitAxes`, `OrbitGrip`, `OrbitAxesShape`, `OrbitAxesPaint` | the axes in the corner and their buttons: whose the mouse is, the parts, where they are, how ImGui draws them. By ImGui and not by `Lines`: letters, rings and tooltips are there, and it keeps the size of the interface |
| `OrbitCamera`, `OrbitView`, `OrbitSide` | a camera that goes round a point as that of Blender; where it is; the sides of the axes, which `look` goes to. No device |
| `AppSettings`, `SettingsFile`, `AppLimits`, `AppQuality` | what a player may change, with its text; the file of it; what of it the card can do; three sets of it |
| `SkyPanel` | the hour of an `EarthSky`, the place, the moon and the clouds in a panel |
| `SettingsPanel`, `ScreenPanel`, `SmokePanel` | the same in a panel; the screen a window is on in another; the settings of smoke |
| `ScenePanel` | what the scene and its shadows draw, and `explain` of a node, in a panel |
| `CoveringThings` | the notes of `explain` on what lies before a thing at its centre: a thing is in or under what is higher and has its middle within its box from above, else behind it |
| `CanvasDisplays` | what the parts of the picture of a `DisplayCanvas`, of `prostor-tone`, are to a player: displays, and what the frames between them hide |
| `AppWindow` | a window, its surface and the display it is on, or the size of one that is not there |
| `WindowText` | the lines of `prostor-text` over what each window shows, display by display |
| `WindowView`, `WindowPasses` | a `SceneView` of the scene over what each window shows, and its legend; the passes that go over what windows show |
| `FloorGrid`, `FloorView`, `FloorGridPush`, `FloorGridGlsl` | lines at each metre of the floor over what windows show; where on it the pixels of a display look, reckoned in `Double`; its shader |
| `SceneMarks` | lines over the scene: what has maps of shadows, what is behind other things |
| `SceneRecount` | the scene counted again and again beside the loop, for the panel and for the marks |
| `WindowPanels` | panels of ImGui over what a window shows, with its input |
| `EngineGlsl` | all pieces of the shaders of the engine by name, to be read or replaced. No device |
| `AppInspector`, `AppPanel`, `PanelPlace` | the keys F1, F2, F11, F12 and the panels of the first two; one of them; where one opens on the middle display |
| `AppPace` | the frames a second and the times of the GPU and the CPU, a line in a corner |
| `AppEye` | sees the picture of the app as an eye does |
| `ShadersChange`, `SettingsChange` | takes the app from one set of texts to another; from one set of settings |
| `HeadlessRun` | what a run without a window does and leaves behind |
| `ShownPixels` | what a window shows, on its way into memory |
| `Gamepad`, `MenuPad` | the first gamepad by the names of its buttons, a part of `FrameInput`; it leads a menu of ImGui |
| `LoadingPanel` | how far all is that is made beside the loop, in a panel |
| `LoopWatch` | how long the system waits for an answer, and where the loop stands. No device |
| `MemoryWatch` | tells that the card is full |
| `StandingLayout` of `StandingModel`, `StandingShapes` and `StandingThing` | a `Layout` in a scene: each of its models once, with the things that are of it, and each shape once for all equal ones; `ShapeGrid` is their lines of a metre; `LayoutDifference` finds what another one changes |

**Natives** come with the modules and are unpacked into the caches of the user, `~/.cache/prostor`: `natives/README.md`. All of a `build.sbt` is in the `README.md` of the project.

## 2. The same frame by hand
`examples/small` holds the whole, with the making of the window and the device (`SpheresByHand`).
```scala
while (!glfwWindowShouldClose(window.handle)) {
  frames.await()                                                   // the GPU, then the display, then the input
  val isSeen = !window.isMinimized && surface.acquire()
  window.glfw.poll()
  clock.tick()
  canvas.resize(window.width, window.height)
  panels.begin(window.width, window.height, clock.dt)              // from here to `end` the program calls ImGui
  input.read(windows, panels)

  camera.fly(input, clock.dt)
  physics.advance(clock.dt)(ball.step(physics.step))
  if (ImGui.begin("Times")) times.draw()
  ImGui.end()
  panels.end()

  val viewpoint = Displays.single(fovY = 1.0, canvas.areas(0).aspect).viewpoint(camera.pose, canvas.areas)
  frames.frame { list =>
    if (isSeen) {
      canvas.begin(list)                                           // exposure, clears
      pass.draw(list, viewpoint, canvas.picture, ball.spheres(physics.share))
      canvas.finish(list, viewpoint)                               // resolve, tone
      panels.draw(list, canvas.shown(0))
      list.show(canvas.shown(0).whole, surface)
    }
  }
  if (!isSeen) Thread.sleep(16)                                    // nothing else holds the loop back
}
```

**Another kind of picture** while it runs, other samples, another format or another scale to the window:
```scala
val making = executor.submit(() => canvas.make(samples = 1, B10G11R11Float, scale = 0.8))     // pipelines and images, on any thread, while frames go on
…
if (making.isDone) canvas.take(making.get)                         // between two frames
```
- `make` prepares whatever program has drawn into the picture (`HdrPicture.prepare`), but not a `Scene`: call its `prepare` before it. 7680×1440 with 8 samples takes 17 ms of
  images alone on the RTX 4080, hence another thread for them too.
- Where there is no memory for both pictures `make` throws and the canvas is as it was.
- **At a scale** the tone draws as many pixels as the picture has, and that is stretched over the window; panels are drawn after it, in pixels of the window. `canvas.areas`, for
  viewpoints, are in pixels of the picture.

## 3. The loop
- **The program owns it.** `nextFrame` waits, reads the input and tells the time; `draw` records and shows. Rejected: `eachFrame { … }`, a callback, for a loop of
  one's own can hold a loading screen, a menu, a test, and an exception goes where the reader expects.
- **Order**: the GPU, the display, the limit of frames, the events, the time; then the program. What is read after the waits is the newest there is.
- **`dt` is a time for motion, not a measurement** (`FrameClock`). Frames are shown at even times, but the thread wakes a little early or late, and a
  millisecond is an eighth of a frame at 120 Hz. The clock learns the period of the frames and gives whole periods, pulled to the real time by a tenth of the error, so it never drifts off; a
  frame a quarter of a period away from that is given as measured. It asks no monitor for its rate, so it holds for any window and any pace.
- **A stall is lost, not caught up**: `dt` is 0.1 s at most. So a breakpoint throws no car through a wall, and nothing else needs a limit.
- **`FixedStep`** takes `dt` and runs the body as often as whole steps fit; `share` is how far the frame is into the next one. `SteppedPose` keeps the last two poses
  and gives the one between them. What is shown is up to one step late, 4 ms at 240 Hz. It has a limit of its own, for it works without the clock too.
- **A monitor that sleeps** gets a frame a second from the driver of NVIDIA, and the loop goes with it, 0.1 s of motion each; `vsync = false` of `app.settings` lets it run (measured 2026-12-23).
- **Without a desktop** GLFW runs on its platform `NULL`: windows, focus, full screen on a monitor of 1920×1080 and the clipboard are in memory and alike on every system, there are no controllers. They have no surface, so no driver is asked and nothing waits: `AppWindow.surface` is null, the picture stays in
  `canvas.shown`. Three monitors are for `HeadlessRun(isOverThree = true)`. Rejected: a true window that is never shown. Its swapchain presents, NVIDIA and llvmpipe on X11, as quickly as that of a shown one (`GlfwWindowBenchmark hidden`, 2026-12-25), but such a window has no focus, GLFW shows it
  for full screen, the clipboard is that of who works there, and on Wayland, not tried, a swapchain may wait for ever for what is not seen.
- **A minimized window** draws nothing, `draw` calls no body, but uploads travel and the program goes on, 60 times a second: the physics, the sound, a game over the net.
- **An exception** leaves through your loop; `Using` closes the app, the app closes `app.scope` first. The frame it was thrown in is dropped whole.
- **What the engine has to say** goes to the standard error: a line that names the thing and the setting that changes it. `tell =` puts it into a log or a console of the program's own, a pass
  of the program says its own by `app.tell`. Who tells says a thing once, not every frame: nothing is filtered on the way. Modules below know no app and take a `String => Unit`.
- **`AppPace`**: GPU is what the card has worked on a frame, the sum of its passes; CPU what the thread of the loop has worked in a turn, your code with it, without its waits for the card, the display and `rateLimit`.
  What works beside the loop, a model that is loaded, is in neither. The card measures its passes in every program, so the line adds its own letters and no more.
  The larger of the two bounds the frames, not their sum.

**Input** is a state of the frame, `FrameInput`, joined of all windows. It stands without a window, so tests write into it. A `MouseHold` takes the pointer when a window has the focus and the pointer is over it; a loss of the
focus lets it go too. While `app.input.needsPointer` it is free and then comes back. `if (hold.read(app.input))` is for a camera of your own.
The click that takes it again is not in the input: call `read` before you ask for the buttons.

**Panels**: outside of `nextFrame` and `draw` ImGui ends the process, with a line of its own. The image panel sees `app.picture` as it is after the resolve and the tone; `app.inspecting.nn.image.record(list)` between two of your
passes shows it as it is there. The inspector is off by default: a game has keys of its own. Others for F1 and F2: `app.inspecting.nn.panelsKey = GLFW_KEY_F3`, `graphKey`.

## 4. Displays and windows
- **`app.look(pose, displays)`** makes the `Viewpoint` of `Displays` (`view/README.md`, "Who looks"). For a small window with three displays give `Displays.row` its pixels: `width = app.width / 3.0, height = app.height`.
- **Nothing is kept**: a frame looks through the displays it is given, so a change is another argument in the next frame. Pixels are not made square.
- **One picture, side by side**, for all displays: one exposure, one choice of LODs, one set of passes. One window with three displays is cut into three equal columns. With a
  window for each every display has its own, whatever their sizes; `Tone.drawPart` cuts the picture up.
- ```scala
  app.monitors.spread = WindowSpread.Three                         // one window over three in a row; `app.window.nn.span()` over any
  // or a window for each
  val monitors = app.glfw.nn.monitors
  app.window.nn.fullScreen(monitors.head)
  for (monitor <- monitors.tail) app.addWindow(1280, 720).window.nn.fullScreen(monitor)
  ```
  With several windows there is a display for each: `look(pose, fovY)`, which has one, is refused. The first window waits for its display, the others take what is ready. Panels are over the first.
- **A cross that is clicked** is told by `window.isCloseAsked` of `app.windows`, for a turn; what comes after it is the program's to decide (decision 25a). If it does nothing, the
  first window ends the loop, `nextFrame` is false, and another is hidden: its display keeps its place in the picture, so nothing the program knows of its displays is wrong now.
  ```scala
  while (app.nextFrame() && !app.windows.exists(_.isCloseAsked)) …   // a cockpit: any window ends it
  if (app.windows(0).isCloseAsked && !isSaved) {                     // an editor: a question first
    app.windows(0).keepOpen()
    isAsking = true
  }
  app.removeWindow(app.windows(2))                                   // after `draw`: one display fewer to draw and to give to `look`
  ```
  A hidden window comes back by `window.nn.show()`; until it is removed the GPU draws its display.
- **A second view** is a `DisplayCanvas` of `prostor-tone`, your own, drawn in the body of `draw`: a pane of an editor is `ImGui.image(ImGuiTexture.of(pane.shown(0).whole), …)`, a mirror reads
  `pane.picture.resolved`. A view another pass of the same frame reads is drawn before it; what `draw` begins with, before it by `app.device.queue.run`.
  One that shows the scene from about the same place, a camera at the back of a car, takes its light and shadows from the main one: `Viewpoint.withOriginOf` and `app.lights.drawn` (`light/README.md`, 3).

### Handles
- **Drawn and hit by the same lines**, so what is seen is what is taken. Where two cross, the one in whose middle the mouse is, by the width of each. Heads of arrows lie outside the rings, and there no ring is taken.
- **Nothing covers them**: `Lines` test the depth, so each point is drawn on its way to the eye, at three times `Camera.near`. In the picture it is where it was, on all displays of one eye; two eyes would see it too near.
- **Of one size**: a share of the height of the display, for pixels are other ones with `scale` and on a screen of 4K. Only what is shown counts, not the `border`.
- **The place follows from two pixels**, the first and the present, and from the present camera: 50 other pixels between change no bit, and the camera may fly meanwhile.
  - An arrow: the point of its line that is the nearest to the mouse **in the picture**, by a formula. Not the nearest point of two lines in the world, which lets the hand slip off a line seen aslant.
  - A square: what the pixel sees of its plane. Over the horizon it sees nothing, and the thing stays. An arrow ends at 100 times the way from the eye, for there its line does.
  - A ring: the angle of that point, and over the horizon that of the way there, so it goes round without a jump. The turns are counted by the nearest angle to the last. One seen within 12° of its edge is a line, and a radius along it is a radian.
  - The cube: twice as large for a radius to the right or up; so it never comes to zero.
- **Seen from its end** an arrow has nowhere to go: it fades from 20° to 5°, and under 12° is not taken. A square seen from its edge the same. A ring is always there.
- **Mouse and picture**: `FrameInput.x` and `y` are in pixels of `ProstorApp.width`, and `Viewpoint.margin` says how far from the corner of the picture they begin.
- **Keys are another way to a `HandleDrag`**, so place, undo and drawing are the same. Keys of a program: while `handles.isHeld` is false; `handles.text` is a line to show; `begin(PlaceMotion.Move, …)` a G from a menu, with `mouseAt`. Each key makes a new one from the same start: nothing of the last axis is left.
  - The mouse is anywhere, so a move counts as if the thing had been taken by its middle; R takes the angle of the mouse round that middle in the picture, S its distance, both with the turns and steps of the handles.
  - Without a letter the axes are those of the camera, up, right, ahead: a square of them is the plane of the picture, the ring around the last turns with the clock, and a number typed after R is so too, as in Blender. A number after G alone goes along x, on a plane along its first axis.
  - A `Placement` has one scale, so letters after S do nothing without `stretches`. A typed size of 0 or below changes nothing.
  - Shift: a tenth of the way from where it was pressed, and no jump when it is let go. The click and the right button that end a drag are taken out of the input until they are up, else a program would choose by the one and a camera turn by the other; `FrameInput.areKeysTaken` tells cameras, for they are asked first.
- **A stretch is a size and no place**: `stretched` gives it for each thing along its own axes, `place` keeps the scale. Along an axis `n` of the world a side `a` of a turned thing grows by √(1 + (k² − 1)(a·n)²), as long as its edge becomes,
  so along `n` it is k times, across it stays, and nothing is ever askew. The places of several go apart about their middle by the same k, along `n` alone.
- **Three sizes**: `follow(…, size)`: balls pull the sides; `stretches = true`: S takes an axis; then `handles.stretched(from, size)`.
- **A lamp**: `follow(…, cone = HandleCone(angle, 3))`: a ball opens it; then `handles.opened(angle)`.
- **Balls and not cubes on the sides**, each in the colour of its axis with a line to the side: the cube is what scales all. A ball is on its side, or 1.9 radii of a ring from the place, beyond the heads of the arrows: on the side itself those of a box of 1 m
  lay on the squares and in the shafts. The opposite side stays, so the place goes half the way. With Ctrl it is the size that is whole, not the way: the side comes back to the lines of the grid if the other is on them.
- **The ball of a cone** goes on a ring around the lamp, from its axis over the side that is to the right in the picture. Its angle is that at which the ball is over the pixel; where the ring is seen from its edge, as of a lamp that shines down seen from above, only the way to the
  side counts, and of the two angles that fit the one on the side of a right angle where it was. One ball and not four: the cone is round. The text and Ctrl go by the whole angle, as a hand from Blender reads it. At its end, or beyond the arrows with a line to it, as those of the sides.
- **Several things** are carried by what the handles do to one place, their middle: `carried` is `place`, `before` undone, the thing's own. Unmoved it is the same to the bit.
- **The price**: 9 µs a turn on the CPU, half of it the search under the mouse; about 1 while one is held. In a frame, scene `handles` of `bench`: 0.10 ms of the GPU with all that is in it.
- **Nothing is allocated**, and a test asks for zero bytes. A line goes into the buffer by numbers: by vectors HotSpot made 26 KB a turn. Whether the place is another one is asked of the numbers of the drag: two `Placement` compared were 208 bytes. What a call takes or gives back is an object whenever HotSpot
  has no room left to inline it, and a turn is long: 40 to 280 bytes in a third of the runs, so `HandleView` answers by numbers.
- Rejected: ImGuizmo (`docs/editor.md`, 2). Another gesture for each kind, W, E and R as in Unity: `moves`, `turns` and `scales` are there for a program that wants it. A second class for the keys beside `PlaceHandles`: a program would join two states of one drag and two steps of undo.

### The camera of Blender
- **One value, `OrbitView`**: a point, a distance and two angles. A glide mixes two of them by the time, `3t² - 2t³` over 0.2 s, the angles the shorter way; a drag or a step of the wheel meanwhile changes both ends, so it neither stops nor jumps.
- **Sides as Blender names them**, after an export of glTF has turned its axes: the front is seen from +z, the right side from +x, and from the top -z is up in the picture.
- Other than there: it stops straight above and below, where Blender goes on upside down; a flight ends at a loss of the focus.
- **A point that goes with the mouse** aside is that of the target's distance, exact to a pixel; `fovY` must be that of `app.look`.
- **Without perspective** (numpad 5) it is a long lens, `Camera.fromAfar`: an eye 100 km and 1000 distances away. An orthographic matrix would be a second way to a ray, a place and a depth in some 25 places of the
  shaders, in `pick`, drags and versions; so all of them hold as they are. A thing of a picture's height nearer or farther is half a pixel off, floats 0.0005 of one, 5 km from zero too.
- Its depth ends at a far plane, `Camera.far`, 1 km and 100 distances behind the point: two planes are told apart at 0.2 mm in a picture 4 m high, 1 to 2 mm in one of 100 m, 10 mm in one of 400 m. With an endless depth it was 1 mm at 16 m and 5 mm at 100 m.
- **Light, shadows, air and glare are those of the eye with perspective**: `Viewpoint.position` and `groupsOfEye`; versions and precise shadows go by the size in the picture, `sizesFrom`.
- Simpler than right: the background is one colour, without the sun, the moon and stars; smoke is as coarse as its cells, and its cut edge is seen; mirrors keep an endless depth; displays turned to one another do not join.
- As the "Auto Perspective" of Blender, on there too: a side is without perspective until the view is turned, `changesPerspective`.

## 5. The sky and the eye
- **Exposure** of a sunny day, EV100 15; `app.exposure = …` before `draw`. It never moves by itself: a helper that follows the light is the program's to call (decision 25).
- **The sky** is an `Environment`, whose numbers change every frame; shaders are compiled with it, so it is one for a run.
- The app opens it with all it stands over and closes it (`view/DESIGN.md`, `EnvironmentStack`). It knows neither `EarthSky` nor `Smoke` by class; the panels do.
- `EarthSky` of `prostor-sky`: `sky/README.md`, "In an app". For a night without lamps `leastNits = 3e-4` of `app.settings.eye` keeps the sky dark; by its default the eye goes on until the glow of the air is grey.
- **The default is `ClearNoon`** of `prostor-view`, an even sky with a sun: it has no hour and no compass that a tool or a first program would have to know, below the horizon there is
  light ground, not a planet at y = 0, and it has no passes. `EarthSky` adds 0.26 ms to a frame in which the sun or the height of the eye changes on the RTX 4080 and
  2.1 ms on the Steam Deck, 0.003 and 0.17 ms to any other at 1280×800, and 40 to 60 ms to the start (measured 2026-12-23). A game with an outside takes it.
- **`AppEye`** sets `app.canvas.tone` and `app.canvas.meter` to an `EyeTone` and a `Meter` of `prostor-tone` with one `Glare`. `follow` gives them what `app.settings.eye` has for them and
  is `app.exposure = adaptation.follow(app.canvas.nits, app.dt)`; `eye.adaptation.dayTone` and `nightFall` are the program's.
  With its `colorShare` the eye gets used to the colour of light too, as far as the game wants, 0 by default: `app.settings = app.settings.copy(eye = app.settings.eye.copy(colorShare = 0.5))`. It is read from the
  picture; a program that knows the light says so by `eye.light = LightColor.of(Illuminance(400, 200, 60))` (`tone/README.md`, "The colour of light").
- **`jump`**: the eye is used to the light there at once, and the windows show what they showed for the frame or two in which it looks. The start is a cut by itself: the first frame has the exposure of noon, the second that of the
  light there is, in the dark the third; without a window too. A second view does the same by hand, with a tone and a glare of its own.
- **`leastNits` of `EyeSettings`**, the darkest it gets used to, cd/m², a quarter of what the lit ground shines:

| Where | |
|---|---|
| day, streets with a lantern every 30 m, a road by the moon | 1e-5, the default |
| a clear night, stars and no lamps | 3e-4 |
| a lamp of 400 cd, 5 m up, in black fields | 0.1 to 0.3 |
| lanterns of 4000 cd, 5 m up, in black fields | 1; no stars are seen by it |
| dusk, the sun just down, lamps lit | 5 to 6 |
| a flight among clouds by day | the default, and `dayRise = 0.6`: clouds are white, and so is the inside of one by a low sun |

  A program that opens the eye as the night comes sets `eye.leastShare`, by which this number is multiplied: `app.settings` are the player's, and what is written there goes to the file.
- **`brightBias = 1`** by day for who sits in a dark cabin, else the road is burnt out, for the cabin has as much say in the reading; back to 0 by night, or a few lamps darken the street. A game sets it by the hour, in steps as fine as it likes:
  the eye goes after it (`tone/README.md`, "What to know").
- **`highlightsFrom = 0.3`** where clouds or snow in the sun are too white: they are darker, the road stays (`tone/DESIGN.md`, EyeTone, has numbers). It is seen at once, for it is the curve and not the eye, and lamps are less white by it at night.

## 6. The scene
- **`app.scene`** is made when it is first asked for, and its shaders beside the loop; a program that never asks pays nothing. It is lit by `app.environment`; `lods` is by default `new LodByError(pixels = 1)`.
- **`draw`** is `select`, the shadows, smoke, rays, mirrors, `prepass`, `opaque`, the body, far lamps, stars, `blended`, `canvas.finish`: a pass of yours draws over what is opaque, `app.picture` has its depth, and glass
  lies over both. One that reads what is drawn by then, hot air or water: `tone/README.md`, "A pass of your own among these". Who needs more between them writes the frame of section 2, with the same calls.
- **Shadows of the sun**: `sun = SunShadows(side = 1024)` in `app.settings.light` takes 24 MB in place of 96, and `app.shadows.bytes` tells. A scene without a light in its sky and without lamps has no maps.
- **`hasRays = true`** of `ProstorApp`: what is a `RayMaterial(m)`, bodies of cars and their glass, mirrors the world and not the sky alone, and so do mirrors of few pixels; the others keep their picture. On a card that has no ray queries
  `app.tell` says so and all mirror the sky. `app.settings.rays` is how, `perPixel = 0` for none, `hasGlass = false` for no panes in reflections; `app.rays` counts. What it costs: `raytracing/README.md`. Not for the Steam Deck.
- **`hasMeshlets = true`** of `ProstorApp`: whatever `load`, `build`, `stand` and `world` bring is cut by the import, and the scene leaves out the pieces that nobody sees; the picture is that of the cut meshes to the last bit. It is said once, at the start: all that
  loads for the scene asks the scene. For things dense near the eye; where versions have done the work it loses 0.1 to 0.2 ms (`docs/meshlets.md`, Measured).

**Numbers in place of the light**: `app.view = SceneView.Overdraw` paints them over all windows, with a legend; what each means is in `docs/faults.md`, 2. The first one is seen when its shaders are made beside the
frames, any other in the next frame; without one there is no pass. `app.viewOpacity = 0.5` leaves the light under it. What the card cannot tell is refused with the reason, and the panel of the scene under F1 says it too.
No `AppSettings` have the view, for they are kept for the next start.

**Lines of what the engine has decided**: `app.marks`, off at first, by a switch each in the panel of the scene. They have `Lines` of their own, for they are seen through things and `app.lines` is the program's to set; they are drawn after the shadows
of the same frame are planned, and make objects each frame.
- `sun`: the squares of the levels where they meet the ground, `eyeHeight` below the eye, 1.5 m: the engine does not know where the ground is. In the colours of `SceneView.SunMaps`, whose borders they are.
- `lamps`: the first metre of each frustum, `lampMetres`, with the side of the map. Whole ones, of a street of 120 lamps, were a net that hid the picture. `boxes`: the precise boxes, with the largest side of their maps. Red: no map.
- `covered`: a circle around each ball that no display draws, for it is behind other things. The GPU culls, so it is `Scene.count` that tells, each 0.05 s, some frames late, with a walk over all objects by the loop. What is outside of the view
  is not marked: nobody would see it.

**A grid of the floor**: `app.floorGrid`, off at first; `height` is the y of the floor, `opacity` its share. One triangle over each window after the tone, so exposure and glare do not touch it: 0.03 ms at 2560 × 1440 on the 4080, and 0.03 more for the depth of the samples.
- A line is white with a dark edge: grey ones were lost on a sky and on concrete. Lines at 1, 10 and 100 m; each kind goes where fewer than 40 pixels are between two of them and is gone at 5, before any could shimmer; by exact derivatives, for each
  of the two directions.
- **The shader has no eye**: `FloorView` gives it two linear sums whose quotient are the metres from a place near the viewer. By the eye in floats lines of an orthographic view, whose eye is 100 km and more away, would shake.
  It ends at the near and the far plane, as things do: a floor seen from its edge without perspective had a fan of lines under it.
- **Hidden by the depth, and what lies in the floor within 1 cm, or 0.2 % of the height of an eye lower than 5 m, hides a third of it**: a lawn whose top is at y = 0 would flicker with a plain test. It reads the farthest of the samples of a pixel and those beside it, else
  leaves were crossed by lines of the ground between them. Glass, smoke and lamps have no depth and hide nothing.
- **Not in files**: under it `savePng`, F12 and the `picture` of `prostor-remote` make their picture anew without it, and F12, which comes while the next panels are made, without panels too. `isInPictures = true` for a program that wants it there.
  Numbers of an `app.view` are not drawn over.

**The start, and work beside the loop.** The system asks a window whether it lives when it is clicked, let go or closed; only a turn of the loop answers.
```scala
val track = app.work("the way of the ghost") { progress =>         // on another thread
  for (i <- 0 until 1000) yield {
    progress(i, 1000)
    ghost.poseAt(i)
  }
}
val panel = new LoadingPanel(app)                                  // the title of the app
while (app.nextFrame()) {
  // null until some `nextFrame`
  if (track.isDone) app.scene.move(car.root, track.result.nn(app.frameNumber.toInt % 1000))
  panel.draw(isAlone = !track.isDone)                              // nothing when nothing is made
  app.draw(app.look(pose))
}
```
- **A window comes to the desktop with its first picture**, not before: no white window, and none that is deaf while the program is made. `fullScreen` and `span` that are asked for before the
  loop come with it, and `close` hides the windows first.
- **The shaders of the sky and of the scene are made beside the loop** at the start. Until `app.isWorldReady` a frame is black with the panels over it: `draw` does not call its body, and no
  exposure follows the dark. A wrong text of `shaders` is therefore thrown by a `nextFrame`. A scene that is first asked for when something has been drawn is made at once, for the picture would
  go dark, and so is all in a run without a window.
- **`app.work(name)(make)`** is for the program's own: a map, what physics needs, pipelines of a pass. `result` is there from one `nextFrame` on. An error is thrown by that one, or
  taken by `onFailure`, as of a model. A result is the program's to close; one that is made for a closed work, or for an app that is closed, is closed if it is `AutoCloseable`. It is
  interrupted then, and waited for: one that never looks at `Thread.interrupted` holds the end of the program back. It must not change the scene, which has one writer. Without a window it is done
  when `work` returns.
- **`app.loading`** has the numbers for a picture of one's own: `done` of `total` parts (a model, each of its images and meshes; what a work has told), `share` for a bar, `name` of what was begun
  first. None falls while `isGoingOn`; they begin anew when all was ready, so a second track has a bar of its own.
- `LoadingPanel` is in the middle of `app.middleDisplay`, that of the last `look`. Over the world it is a box, `isAlone` hides the world.
- **Nothing is seen before the first `draw`.** What a program makes by itself for longer than a tenth of a second belongs in `app.work`, with turns of `LoadingPanel` until its `result` is there: `main` of `islands`.
- **`app.watch.longest`** is the longest time without an answer, in seconds. A loop that stands for a second is told of by `app.tell`, from another thread, with the line of the program it stands at.
- **A card that is full** is told of by `app.tell`, once, with what takes the most: frames are slow then, and nothing else says why. `device.allocator.strayedBytes` is what lies beside it now.
- The first picture comes after 2 s on the RTX 4080 and on the Steam Deck, the world a tenth later, with nobody waited for longer than 0.13 s; without the cache of the driver 2.2 to 4.8 s: section 10.
- **A cache of Java 25 takes 40 % of what is left**, for most of it is Java that warms up: run once with `-XX:AOTCacheOutput=game.aot`, ship the file and start with `-XX:AOTCache=game.aot`. On the Steam Deck the
  first picture came 1.6 s after the start of the process in place of 2.65. All of the program must be in jars, and a cache is for one Java and one set of jars.


**Loading**
- `app.load(file)` stands at zero until it is moved; `app.load(file, places)` is a forest, a `FlatArray[Placement]` as in `scene.add`, of which `scene.move(trees.root,
  7, pose)` moves one. **`app.build("tower", places)(Tower.model)`** does the same with a `Model` that a program makes or changes, on the thread that loads: the memory
  is given and freed, LODs and mips are made. So it is the place for `GltfReader.read(file).withMaterials(…)`, and for taking the triangles that
  physics needs: later they are gone.
- **`car.root` is a node of the scene from the first moment**, so a game places, hides and moves it without asking. What the model brings is there when `car.isLoaded`, with rays once they can meet all of it, a few frames later,
  from one `nextFrame` on and never in the middle of a turn: `car.node(path)`, null before, `car.turn(path, yaw, forwards, clockwise)` for wheels and a steering wheel, `car.turn(path, rotor)` for all else, which do nothing before, `car.model` with its materials and its box, `car.notes`, what was ignored in the file:
  look there first if it is drawn wrong. `scene.emit` too needs something that shines, so it is for a model that is there.
- **In its place stands a magenta box**, a metre high, on the ground, for what is missing must be seen: the colour of what is wrong here, as NaN is in a picture. It
  shines by itself, as bright on the screen at night as at noon: the emission of a placeholder is in whites of the screen, not in cd/m². `EyeTone` leaves it magenta
  while white is 1 cd/m² or more; in a darker night it is a bright box without a colour. `placeholder = null` of `ProstorApp` for nothing, or a `Model` of your own.
- **An error is thrown by the next `nextFrame`**, a `ModelException` with the path of the file: nobody has to ask for it. `app.load(file).onFailure(why => …)` takes it
  instead, for an editor; the box stays (decision 25a).
- **Threads**: `load` and all else of the app is for the thread of the loop: a node is a change of the scene, and that has one writer. Rejected: `load` from any thread,
  as first planned, for nobody gains by it: it returns at once. Reading, import and copying go to `executor`, the common pool if none is given.
- **Two loads of one file are two models**, read twice, painted and closed apart; for many of one kind give places. Images they share, as any files do, lie on the card once.
- **A file is prepared once**: models and images are kept in the caches of the user, `~/.cache/prostor`, and read from there while the file and all it names are what they
  were: 1.4 million triangles and 29 images are there in 0.15 s, not in 5.4, in 0.4 as the first load of a program. `cache = null` of `ProstorApp` for none, or another folder. Beyond `cacheBytes`, 20 GB, what was used longest ago
  is deleted beside the loop; `tell` hears once if this run alone uses more. The rest, and how a tool prepares files beforehand, is in `import/README.md`, Prepared models. `app.build` keeps its images only; `app.load` of a `ModelSource` keeps all.
- **The first turn that draws any object takes 20 to 30 ms**, of a program that has drawn an empty scene before, be it the magenta box alone: it is Java that goes the way of drawing for the first time, 22 to 28 ms
  of the processor in some hundred places, no copy, no pipeline, no collection. The turn in which the first model arrives takes 10 to 15. Checking the types of push constants beforehand gave 4 ms of it: not taken.
- **Freed** by `car.close()`, not by `scene.remove(car.root)`, before it is loaded too, or with the app, which waits for a reading that is on its way: it is
  interrupted and ends in a moment.
- **Runs without a window load at once**, inside `load`, else two of them would differ; `loadsAtOnce = false` of `HeadlessRun` is for a test of what is seen meanwhile.
  `draws` of it leaves out pictures that a test does not look at: 60 ms each on llvmpipe at 1280×540, where the rest of a turn takes 1 to 3. `pick` and `explain` make lists of their own, so they answer all the same; an old pixel would be taken for a new one, and is refused.
  An error waits for `nextFrame` there too.

**`app.stand`**, a `Layout` in the scene:
- **A thing is an empty node with its model under it**, a box of magenta until that is read. So `node(name)` is one and the same from the first moment, through another model and another file, and what a game has hung on it stays.
- **`show` walks both sorted trees at once.** What is the same object costs a comparison of references; what is another object and equal, all of a file that is read anew, is not touched either. So nothing is loaded twice, and a thing that the
  program has moved by `scene.move` stays there until its line has another place.
- **A model of the layout is a `SceneModel`**, for `scene.change` paints all things of one: a red car and a blue one are read twice and have two meshes on the card, the images are one. It is read when the first thing of it comes and closed when
  its line goes. Another colour or lamp in its line changes what stands; another file loads it, with the magenta box meanwhile.
- **A shape is made on the thread of the loop**, not by the executor: a wall that follows the mouse would be a magenta box meanwhile. Its value is the key, so equal ones share a mesh and a material, and a size that no thing has any more is
  closed at once: a drag leaves nothing behind. Each move of the mouse is a new mesh: 0.2 to 0.9 ms for a box, a ramp, a cylinder or a cone, 1.4 to 3.1 for a ball, median of 600; 4 to 10 ms in the worst of a hundred (`ShapeBenchmark`, load of the machine 50, 2026-12-25).
  1000 things of 1000 sizes stand up in 1.5 to 1.7 s, cold and under that load, before `stand` returns; equal ones cost a node.
- **`readChanged` holds the stamps of all files that a model was read from**, `NeededFiles`: each taken before the file is looked at, so that what is written in the midst of a reading is a change too, and of files that are not there.
  Blender writes a `.gltf` before its `.bin`: a reading in between fails and names the `.bin`, and its coming is the change that has it read again. Models out of the cache tell the files they were made of (`needs` of `ModelCache.load`).
  Nothing is waited for till an export is over: a reading of a half costs a thread some time, and a rule of "still for a second" would cost each export that second.
- **What a line asks of a file and the file has not**, a material or the node of a lamp, is told by `app.tell` with the names there are; all else is shown.
- `emission` of a `LayoutMaterial` lights no lens and nothing around: a lamp does.
- **A lamp by itself hangs on the node of its thing**, and other numbers in its line are put into the same `PlacedLamp`: its map of shadows stays where only the light changes, and a `factor` that the game has set too.
  Another angle draws its map once, and so does another strength in a lamp without a `reach`, for that goes with it.
  1000 of 800 cd over a floor stand up in 24 to 39 ms and cost 0.2 to 0.35 ms of the GPU at 1920 × 1080, the thread of the loop nothing that could be seen. A strength that is dragged among them: 5 ms a turn, for the grid of lamps is laid anew as the reach of 28 m grows; none with a `reach` of its own
  (RTX 4080, load of the machine 9, 2026-12-25).

## 7. Models as fine as is needed, worlds
`loading/README.md`. `app.world` is refused without `sceneLimits`.

## 8. Settings
- **A setting lives in the brick it belongs to** and is changed there: samples, format and scale in `DisplayCanvas`, the error and the switch of a LOD in `LodByError`. `AppSettings` is one
  immutable value that gathers them, and no brick knows of it. `app.settings` is what was asked for last, so two changes in a row add up.
- **A change takes effect whole, in a `nextFrame`**, never between it and `draw`: what is free with the rest. What must be made for it, pipelines and images, is made by
  `executor` while frames go on as they were; till then `app.isChanging`. Of several asked for meanwhile the last wins, and asking for what is drawn takes the change back.
- **Passes of one's own follow**: ask `app.picture` and `program.pipeline(state, app.picture.kept)` in the body of `draw`, as the examples do, and there is nothing to do.
  A picture kept in a `val` over a change is closed, and refused by name when it is next drawn into. Another `DisplayCanvas` has a picture of its own and stays as it is.
- **What the card cannot do is refused by name where it is asked for**, and nothing changes; `startWith` too, hence `nearest`.
- **What cannot be made**, for lack of memory, is given up: what was drawn goes on, `settings` are again those, and `app.settingsFailure` says why. It is not thrown, as an
  error of a model is, for the frame is whole.
- **Memory**: from the start of a change to some three frames after it both pictures are there; `view/DESIGN.md` has their sizes. Pipelines of what was drawn before stay, so the way
  back compiles nothing.
- **Shaders of the scene that only another setting needs**, for its samples, its colours, its rays from or to 0, are made by the same change, beside the frames (`scene/DESIGN.md`, section 6): the picture is that of before till they are there.
  `app.prepare(settings)` makes them earlier. What a change of a material needs is made in the frame, and `ShaderWatch` tells of 0.03 s and more. `app.shadersInWork` is what is left.
- **A number out of its range is mended in a file and refused in a program**: a file is written by hand too, and one such number of it ended the program at each start (2026-12-26). Only that number is changed, all else of the player stays. `nearest` does it for what
  stands alone, the reading of the lines for `eye`, whose constructor refuses it. `light` and `rays` do not mend yet: with a number that they refuse the file is one that is not understood.
- **`eye` is what an `AppEye` reads**, `highlightsFrom` among it: whose eye it is, not which screen. `hidesBands` is a pattern for the steps of the screen and stays outside.
- **Runs without a window change at once**, in the next `nextFrame`, else two would differ; `loadsAtOnce = false` as for models.
- **Settings and shaders** may change at once: what is made for one begins when that for the other is taken, so neither compiles in a frame.
- **`SettingsFile` keeps lines that differ from `usual`** and not all: with all of them a program could never change a default for who has once moved a slider. It is written beside and put in place, so a program that is
  ended meanwhile leaves the file of before. One that is not understood goes to `….bad` when the next is written. The program says when to save: `islands` does when the mouse is let go, and keeps the numbers of the desk alone.
- `SettingsPanel` shows them all in a window of ImGui, what costs the most first, with what each gives under the mouse; it is among the panels of F1.
- `AppQuality.Light`, `Usual`, `Finest` are a picture and its shadows for the strength of a card: `app.settings = app.limits.nearest(AppQuality.Light.of(app.settings))` leaves the eye and the display.

| What a program may want to change | Costs | Where |
|---|---|---|
| `lodPixels`; `lodBand`, whether a LOD switches softly or, at 0, at once (scene/README.md, 2) | nothing | `LodByError`; a rule of one's own has settings of its own, and these are refused |
| `skipsCovered`, on by default: things behind others are found and not drawn, the picture is the same. It takes 64 MB at 7680×1440 with samples, and 0.2 ms there where nothing is hidden (scene/README.md, 2) | nothing | `Scene.skipsCovered` |
| `cullsMeshlets`, on by default: pieces of meshes that are not seen are left out, the picture is the same; offered with `hasMeshlets` | nothing | `Scene.cullsMeshlets` |
| `vsync` | a swapchain | `AppWindow` |
| `rateLimit`, frames a second at most, 15 to 1000, 0 for none; `variableRate`: below | nothing | `FrameLimit`, `FrameClock` |
| `screens`: numbers; a signal | nothing; a swapchain, images and pipelines | `DisplayCanvas.screens`, `Tone` |
| `scale`, pixels of the picture for one of the window, 0.25 to 2 | images | `DisplayCanvas` |
| `border`, pixels of the window drawn beyond the outer edges of all windows and behind the frames between them, and shown nowhere, 0 to 256 | images | `DisplayCanvas.look`, `Viewpoint.withBorder` |
| `samples`, `color` | images and pipelines | `DisplayCanvas`, `Scene.prepare` |
| `light`: shadows of the sun, of lamps, in precise boxes, their filter (`light/README.md`, 4) | images; the penumbra of the sun shaders, beside the frames | `LightMaps` |
| `rays`: how many a pixel, whether they meet glass, how far they go (`raytracing/README.md`, "In an app"); offered with `hasRays` | nothing | `SceneRays` |
| `eye`: `glare`, its strength, 1 is the eye; `age` and `pigmentation` of the eye that scatters it; `toLight`, `toDark`, the speeds of the eye; `slowWithin`, how near to the right light it slows down, so that it does not follow each lantern; `leastNits`, the darkest it gets used to; `dayRise`, how much brighter than a field clouds and snow in the sun are shown; `brightBias`, how far what is bright outweighs what is dark; `highlightsFrom`, of the peak of the screen, from where light is bent to fit under it; `colorShare`, how far it gets used to the colour of light, and `toColor`, how fast; beside it `hidesBands`, a pattern in place of the steps of 8 bits | nothing | `Glare`, `Meter`, `EyeTone`, `EyeAdaptation`: `AppEye.follow` sets them; without an `AppEye` they do nothing |
| exposure, another tone or meter, `dayTone`, `nightFall`, displays, the sky | nothing | a line between two frames, not among `AppSettings` |
| `rigs`, how the monitors stand | nothing; images when the frames hide more | `AppMonitors`, `Displays` |
| `spread`, how far the first window goes over the monitors | images | `AppMonitors`, `DeskWindow` |
| the number of windows, their sizes | images | `addWindow`; the window itself |
| the memory of a scene | nothing to set: its buffers grow; `sceneLimits = SceneLimits.ofCard()` of `ProstorApp` makes them of a fixed size, for a new start | `SceneLimits`, `scene/README.md`, 7 |
| the largest mip of textures | the models are loaded again | the import |
| anisotropy, 16 | all materials written again; not built, for on the Deck it costs nothing | `MaterialTable` |
| validation, the card, the GLSL of the sky, types of materials | a new start | arguments of `ProstorApp` |

**More to come** stands in the same value, with a default, so files of before are read.

**The border** keeps the halo of a lamp that has just left the screen. Pixels of `(0, 0)` to `(app.width, app.height)`, `app.pixel`, panels and png are of what is shown, as without it;
`app.picture` and `canvas.areas` have it. `app.look` draws it; a viewpoint of one's own goes through `canvas.withBorder`, else it is black there. Edges where displays touch have none.
- **What the frames of two monitors hide is drawn too**, for a lamp there would take its halo from both: as wide as the gap of `Displays`, at most `border` from each side. It is a display
  more, a narrow one that stands between the two, so nothing is drawn twice and no light counts double. In `app.picture` these strips are to the right of all that is shown, which stays
  where it was. The picture is made anew, within `look`, when a gap becomes wider or narrower by a pixel. A strip takes the peak of the screen on its left.
- 16 is for lamps of an evening, 64 for a street at night; **for high beams and the sun no border is enough**: their halo is cut off at the edge. One computed from the list of lamps
  would not be, and is not built; it in its turn knows no lit window and no glint, which a border has.
- It costs its pixels in every pass, at 64 some 11 to 16 % more at 1280×800: section 10.
- **The meter reads it** with the rest: it weighs 1.3 to 2.1 % at 16 and 4.5 to 7.9 % at 64, under the tenth that the meter leaves out at each end, and the veil of a lamp out there is right.

**A screen with a variable rate** (VRR, G-SYNC, FreeSync) shows a frame when it is ready. `variableRate = true` is for it, with `vsync`:
- **Frames come a little slower than its highest rate**: at that rate the program waits for the display again, a frame late. A frame takes 0.28 ms more than the shortest one: 59 a second
  at 60 Hz, 138.5 at 144. Blur Busters found 2 frames a second under the highest rate enough, and advise 3, or 3 % of a fast one.
- **`dt` is the time that has passed**, not whole periods: there are none.
- **The player tells it, for no system here does.** `VK_EXT_present_timing` has a word for it, and on 2026-12-23 it said nothing: `vulkan/DESIGN.md`, "Frames and windows". The rate is that of the monitor
  of the first window; where it is 0, a virtual one, set `rateLimit`. The user must have switched the variable rate on in the system.
- **On a screen of a fixed rate** it makes some frames stand twice, three a second at 90 Hz: leave it off there.
- `rateLimit` serves any screen, to save a battery. A fixed one is even at its rate divided by a whole number only.
- **Never seen on such a screen**: that it is even to the eye, that the delay falls, what it does under its lowest rate, the dock of the Deck.

**The screens** are in it by their displays, each a `Screen` of `prostor-tone`, whose README has what its numbers mean. A window is drawn for the one it is on.
```scala
val window = app.windows(0)
println(window.display)                      // DP-0, 597x336 mm
app.settings = app.settings.withScreen(window.display, Screen(VulkanSignal.Hdr10, white = 200, peak = 1000))       // asks for HDR
Option(window.refusal).foreach(println)      // after a nextFrame: this window has none, and which it has
```
```
screen.1 = DP-0, 597x336 mm
screen.1.signal = Hdr10
screen.1.peak = 1000.0
```
- **A display is known by the name GLFW gives and its size**, for on X11 the name is only that of the socket: another monitor in it begins anew. Of two alike the right one is `… (2)`.
  On Wayland GLFW does not tell where a window is: unless it is full screen it counts as on the first monitor. Without a window the display is the title, `Hello`, then `Hello 2`.
- **A file of another machine does no harm**: displays that are not here are kept and change nothing, and where the window has no such signal the picture is for sRGB with the same
  corrections. Asking for HDR is never an error: `settings` stay what was asked for, HDR comes with the next swapchain that has it, and `window.shownOn` is what the frame is drawn for.
- **Another signal is made beside the frames** as samples are, images and the pipelines of the tone and the panels; also when a window is moved to a display that has one. That
  `nextFrame` makes a swapchain too, which waits for the GPU. A window that turns out to have another signal than it offered gets its images within the frame.
- **`shownPixels` gives sRGB of 8 bits**, for files and comparisons know no other: of a window for HDR, or of 10 bits, the picture is drawn once more for `Screen.neutral`, panels over it. One of 8 bits is copied as it is shown, corrections too, and drawn once more, with the corrections, where the
  overlay or the grid of the floor is to be left out. `savePng`, F12, `HeadlessRun` and the window of `prostor-remote` are this one call; a frame that nobody asks for pays nothing. In a frame whose exposure jumps the window keeps what it had, and a picture without the overlay is of the new one.
  **Whoever asks need not know whether a frame was drawn**: `shownPixels`, `hdrPixels` and `pixel` read the last picture, from the images it was drawn into (`DisplayCanvas.drawn`), with the size and the signal it had. The window may have got others in the `nextFrame` before, where F12 comes, or in a turn whose window
  gave no image; then those of now are empty, and asking them threw. A window that had no picture by its first `draw` is blanked in it. Rejected: a question to ask before, or null: each caller would need it, F12 too; the frame drawn though nobody sees it: F12 comes before the `draw`, and a minimized window would cost a frame.
  Where the panels are drawn once more they are those of the last turn, stretched to the picture.
- **`hdrPixels` is the light those pixels are made from**: the resolved picture before the glare and the tone, of the same window and frame, so of the size that `scale` gives. The border and what the frames of monitors hide
  are left out. Half floats as the picture has them, times `nitsOfOne` cd/m²: in cd/m² themselves a half would end at 65 504, under a lamp or the sun, and lose a dark night. A picture of 4 bytes a pixel is turned into halves by the card.
  88 MB at 7680×1440 until `close()`. A format of files is the program's.
- **The memory is that of the readback until `close()`**, not an array made for each: `prostor-remote` takes a part of it, and a png is packed from it.
- **`SceneShot`** is the scene from any place, or in any `SceneView`, that the windows show nothing of: one list beside the frames with a canvas and maps of light of its own, all lamps at once, for there is no next frame to spread them over. The environments are asked as for a frame, by the exposure of the shot: the moon is that of its eye.
  The rest it shares with the frames, which stay as they would be to the bit; under clouds a byte may differ by one, for they compute a part of their next picture in each list. No passes of the program, no glare. `prostor-remote` is made on it.
- Panels are as bright as white paper, not as the peak.
- `ScreenPanel(app, window)` shows it all in a window of ImGui. `sbt screens` has it with cards, lamps and the chart to set a screen by.

**Three monitors** are `prostor-monitors`, whose DESIGN has why the numbers are what they are; here is what an app does with them.
```
spread = Three
rig.1 = DP-2, 597x336 mm
rig.1.count = Auto
rig.1.frame = 0.008
```
- **Every program is right on three monitors without a line of code**: `look(pose, fovY)` gives three displays while the window lies over three, else one as ever, bit for bit. A program that shows one display, a viewer
  by `OrbitCamera` or `Displays` of its own, would be a strip of 48:9, so F11 goes between two there, by what its last `look` was: `app.monitors.refusal` says so.
- **`look(pose, app.rig)`** is the world in its true size, once the player has measured: for a cockpit. `app.monitors.isTold` says whether they have.
- **The angle of a program is the first word and the player's the last**: `look(pose, fovY)` takes `fovY` until a scale is told in the panel, of one monitor and of three apart, and `look(pose, app.rig)` the true size until then
  (`monitors/DESIGN.md`). So no slider is idle in either. An exact angle, for a film within a game, is `Displays.single(fovY, aspect)` or a rig without scales.
- **The rig is kept as `screens` are**, but by the middle monitor of three, whichever of them the window is on, so it is the same in a window and over three. A guess is not kept.
- **F11 moves the window at once and writes `spread`**, for the next start. A `nextFrame` follows `spread` only when it has changed: a window that the user has taken out of full screen, or whose monitor is gone, is not
  pulled back. Where three are asked for and there are none it is full screen on one, and the setting stays for the day they are back.
- **Panels of the inspector open on the middle display**, and are laid there anew when that has moved: `PanelPlace`. Text is there by default, `WindowText`.
- **`--three`** of a run without a window makes the picture of a window over three monitors, three times as wide.
- **A window for each, or one over all**: with three windows each has a monitor, one is cut. Both show the same, pixel by pixel.
- **`hiddenPixels`** are the place of the border, nothing is added for it.
- `MonitorsPanel(app)` in a window of ImGui, as `sbt screens` has it.

**To see HDR on the Steam Deck**, whose OLED panel shows 1000 cd/m². KDE, its desktop, offers `Hdr10` too and shows no HDR; the Game Mode does. Not tried yet.
1. From the computer: `DECK="ssh [options] user@host" tools/deck run small me.kright.prostor.examples.screens --headless 2`. It draws two frames without a window and leaves
   `~/prostor/small/screens.sh`, which opens one.
2. On the desktop of the Deck: Steam, Games, Add a Non-Steam Game to My Library, Browse, that file, Add Selected Programs.
3. Return to Gaming Mode. The Steam button, Settings, Display: HDR is on.
4. Library, Non-Steam, `screens.sh`, Play. In the panel "Screen" choose "HDR10". If it is not there, the Game Mode offers this window no HDR.
5. Move "peak brightness" from 203 to 1000. The lamps above get brighter one after another, each brighter than the one left of it, and the glare round them gets less; the cards, the ground and the
   panel stay. Back at "SDR, 8 bit" the brightest lamps are all the same white.
6. `chart` shows the picture to set `peak`, `black` and `gamma` by.

## 9. Shaders of one's own
```scala
val flat = new GlslReplacement("lit", """
  struct Lit { vec3 nits; float behind; };
  Lit lit(Surface s, SurfacePoint at) { return Lit(4000.0 * s.color, 0.0); }""")
val app = new ProstorApp("Hello", 480, 270, run, shaders = ArraySeq(flat))
```
- **`shaders`** reaches the scene, the sky, the tone, what is made with `app.glsl`, and all variants of each. `GlslReplacement.read("lit", Path.of("shaders/lit.glsl"))` is one from a file.
- **What there is**: `EngineGlsl.pieces`, by name; `println(EngineGlsl("lit").text)` is a text to begin from, and its head says what it has to give and what it may call. The rules, a call of the
  engine's own function from the one in its place and numbers of one's own among them: `glsl/README.md`, "Shared GLSL".
- **A mistake** is an exception with the file and the line of the program, where the shader is made: in the constructor, by the first `app.scene`, or by a `nextFrame` for what is made
  beside the loop. One in `blended.frag` shows with the first glass, unless `compiling` is `Beforehand`: for who writes shaders.
- **A name that no shader has** is an exception of the first `nextFrame`, with the names there are; by then the passes of the program are made, whose pieces may be replaced as well: by a mod, say.
  One that is right and is in no shader made so far, `eye_tone.frag` without an `AppEye`, is told by `app.report` and `app.glsl.unused`.
- Not among them are the shaders of ImGui and of the inspector: tools, whose texts are not made of pieces.
- A program that replaces nothing has the same SPIR-V as before there was a way to (compared for all 55 shaders, 2026-12-23).
- **While the program runs**: `app.changeShaders(ArraySeq(GlslReplacement.read("lit", file)))`, by a key or whenever the program sees that a file is another. These are all the replacements
  from then on, `ArraySeq.empty` is the engine alone. `executor` compiles the shaders that have the piece and makes all their pipelines while frames go on as they were; one `nextFrame`
  goes over to all of them, till then `app.isChangingShaders`. The last call wins. Without a window it is done by the next `nextFrame`, as loading is.
  - **If a text is wrong** all stays as it was, `app.shadersFailure` says why, with the file and the line, and so does `app.report`; it is not thrown, for the frame is whole (decision 25a).
  - From asking to the frame that has it, a box, `EarthSky` and `AppEye` at 1280×720, medians of 4, RTX 4080 / Steam Deck: `lit` 0.66 / 0.47 s, `position` 0.19 / 0.39, `srgb` 0.07 / 0.04, `air` 1.1 / 1.2.
    The longest turn of the loop meanwhile was 13 / 6 ms, without a change 11 / 3 (2026-12-23; the first machine under a load of 25, the median turn 1.5 ms on both).
  - Passes and materials of the program follow too, if they are made of pieces with `app.glsl`; a `VulkanPipeline` kept in a `val` stays good.
- Which layer to go down to when a text is not enough: `docs/architecture.md`, Layers.

## 10. Measured, and rejected
**The start**
- Measured from `main`, 1280×800, `EarthSky`, `AppEye`, a scene and ImGui, 2026-12-23 (`StartBenchmark`):

  | s, the median of four | the driver's cache | first picture | the world | longest without an answer | all on the loop, a window from the first second on: first picture |
  |---|---|---|---|---|---|
  | Steam Deck | on | 2.07 | 2.18 | 0.10 | 2.33 |
  | | off | 2.21 | 2.68 | 0.12 | 3.40 |
  | RTX 4080, the processor busy with others | on | 2.11 | 2.23 | 0.13 | 2.32 |
  | | off | 3.81 | 4.82 | 0.29 | 6.03 |

- **Programs of the scene are made side by side** by `executor`, `scene/DESIGN.md`, section 6. A street with a car and a driver that has never seen the shaders, medians of five, before and after
  (`StartBenchmark` of `street`, RTX 4080, 2026-12-24):

  | | the world, s | all models, s | the first turn that shows the world, ms |
  |---|---|---|---|
  | | 3.2 → 2.6 | 3.3 → 2.8 | 111 → 151 |
  | with clouds, whose programs, nine then, eleven now, are made beside the scene one after another in 0.85 s | 3.6 → 2.9 | 3.7 → 3.0 | 139 → 150 |
  | with rays | 3.5 → 2.6 | 12.8 → 5.5 | 124 → 235 |

  That turn is the longest: Java loads and links there what a frame calls, and the sooner the world comes the less of it is warm. All others take 60 ms at most, before and after. On a processor busy with others all of it takes up to twice as long.
- **When shaders are made** (`compiling`, `scene/DESIGN.md`, section 6): the street of `examples/street`, its car, seven types of one's own, three of them traced, with rays, 1280×800, RTX 4080, three starts each by turns,
  the machine under a load of 8 (`FirstStartBenchmark` of `street`, 2026-12-26). Seconds, and in brackets those of the processor:

  | | the driver's cache | first picture | the world | all models |
  |---|---|---|---|---|
  | before, all kinds of each type with the models | empty | 2.4 to 2.6 | 3.6 to 3.9 | 14.5 to 15.7 (127 to 138) |
  | | full | 2.0 to 2.2 | 2.4 to 2.6 | 2.6 to 2.8 (22) |
  | `WhenNeeded` | empty | 2.4 to 2.5 | 3.3 to 3.4 | 7.0 to 7.6 (57 to 63) |
  | | full | 2.3 to 2.35 | 2.4 to 2.5 | 2.4 to 2.5 (19) |
  | | empty, `pipelineFolder` full, 7 MB | 2.4 to 2.45 | 2.5 to 2.6 | 2.6 (18 to 20) |
  | `Beforehand` | empty | 3.4 to 3.5 | 3.7 | 15.0 to 15.6 (124 to 132) |
  | | full | 2.4 | 2.5 to 2.6 | 2.6 to 2.7 (22 to 24) |

  - Without rays, an empty cache, two starts each: all models 5.2 to 5.3 s (50 to 53) before, 3.7 (34) by `WhenNeeded`, 5.5 (50) by `Beforehand`.
  - Later, `WhenNeeded` and an empty cache: rays switched off are off after 1.1 to 1.2 s, no turn over 0.05 s meanwhile; red paint that becomes glass halts the loop for 1.4 to 1.6 s, with a full cache 0.04. `Beforehand`: 0.15 s and none.
  - What `WhenNeeded` still makes is one program of colour with rays, 1.5 to 1.9 s alone, for each traced type that a model has, and a second for its switch of versions.
- Rejected: the libraries of shaderc and Vulkan loaded by a thread while GLFW starts, 2.51 s in place of 2.57 on the Steam Deck.

**The collector of garbage** (`islands` flown by itself at 120 frames a second, 1600×900, without a window, 2026-12-25)
- The options of the programs of this repository are in `tools/program.jvm`: `run` of `build.sbt`, `tools/deck` and both sides of `tools/bench` take them from there. A library cannot choose a collector, so `ProstorApp` with a window tells of ZGC
  by `CollectorAdvice`, unless the program is started with any `-XX:+Use…GC`: who has named one has chosen, and needs no setting to be left alone.

  | | the longest pause of a loading, ms | of a flight of 90 to 100 s | most memory of the process |
  |---|---|---|---|
  | RTX 4080, 32 threads, busy: G1 as Java takes it | 28 to 76 | none | 8 to 11.6 GB |
  | G1, `-Xmx2g` | 46 | one, 5.5 ms | 2.9 GB |
  | ZGC, `-Xmx8g`, softly 3 | 0.04 | one, 0.03 ms | 9.4 to 9.7 GB |
  | Steam Deck, quiet: G1 as Java takes it | 19 to 33 | one, 5 ms | 3.0 GB |
  | ZGC, `-Xmx8g`, softly 3 | 0.04 | one, 0.03 ms | 3.8 GB, 7.9 of 14.8 stay free beside the card's |

- **So a flight alone does not show it**: a frame of the loop leaves some 100 KB of garbage, and G1 collects once in 100 s or later, for less than the 8.3 ms of a frame at 120 Hz. What ZGC takes away are the pauses of loading, and so of a world that comes while one drives.
- **8 GB**: 32 threads that make the islands fill 5 to 7 GB before ZGC has done a collection. With `-Xmx4g` 200 to 300 times a thread waited for memory, up to 130 ms, that of the loop 1 to 3 times; with 6 GB 60 to 130 times; with 8 GB 0, 13 and 63 times
  in three runs and the loop never. The Deck, 8 threads, fills 2.8 GB and waits for nothing. The import of a model of 250 MB, 24 images of 4096² and 4 million triangles, holds 1.2 GB and is as quick with 2 GB as with 8; with 1 GB its threads
  wait 2000 times. Without the soft limit ZGC took 12.9 GB of the 125 for it, with it 7.2.
- **ZGC takes no time of the loop that is seen**: on the Deck 4.46 ms of the processor a frame with either, on the RTX 4080 −4 to +3 % in 60 turns of `live-large`, `street-night` and `islands`.

**A layout** of 100 000 things of 20 models that were boxes, of shapes today (`LayoutBenchmark`, RTX 4080, the processor busy with others, three runs, 2026-12-24); ms, warm:

| | |
|---|---|
| all of it stands up | 240 to 300 |
| `show` with one thing moved | 1.2 to 6: the walk over all |
| `show` of the same file read anew | 8 to 22 |
| `show` of what stands already, and any frame | nothing, and no allocation |
| memory of the heap, a thing with its two nodes | 1.4 KB |

A drag need not wait for it: the editor moves the node by `scene.move` and shows the layout when the button is let go.

**A border** (section 8)
- A lamp of 8 pixels in a window of 1280×800, 57° high, its grey ground at 80 of 255. A pixel 20 inside the edge falls by so much when the lamp is no longer drawn, in two steps of 2 pixels
  (RTX 4080, 2026-12-23):

  | the lamp over white | border 0 | 16 | 64 | 256 |
  |---|---|---|---|---|
  | 30 times | 3 | 0 | 0 | 0 |
  | 1000 | 67 | 19 | 2 | 0 |
  | 30 000 | 172 | 160 | 49 | 4 |

- It costs its pixels in every pass: the drive at dusk takes 0.27, 0.27 and 0.30 ms of the RTX 4080 with 0, 16 and 64, and 3.85, 3.93 and 4.48 ms of the Steam Deck, 1280×800.
- Three monitors of 2560×1440 with two frames of 8 mm at each corner, a border of 64, the cabin at dusk on the RTX 4080 (2026-12-23): 2.49 ms without, 2.72 with the outer edges alone, 2.83
  with the two strips of 78 columns behind the frames. They are 2 % of the pixels and 4 % of the time, for what stands across a corner is drawn once more. Wider monitors in place of strips
  would save that, and what is shown would lie in the picture with holes between.

**`variableRate` and `rateLimit`** (section 8)
- Measured on the Steam Deck, 90 Hz and fixed, an empty window on its desktop, 2026-12-23, median:

  | | a frame, ms | the wait for an image, ms |
  |---|---|---|
  | `vsync` | 11.04 | 9.8 to 10.4 |
  | and `variableRate` | 11.49, 11.39 was asked | 0.11 |
  | and `rateLimit = 45` | 22.35, 22.22 was asked | 0.10 |
  | without `vsync` | 0.34 to 0.46 | 0.07 |

**Settings that change**: a drive along the street of the examples while they do (`SettingsBenchmark` of `street`, 2026-12-23, 1280×800, the caches of the drivers off, no window):
no frame came late, at 120 a second on the RTX 4080 and at 60 on the Steam Deck. On a computer busy with other work, 16 to 40 threads of 32, some do, when nothing changes as well.

| ms | RTX 4080 | Steam Deck |
|---|---|---|
| a turn of the loop, without its sleep, when nothing changes: median, longest | 0.2 to 0.9, 6.0 | 1.2, 2.2 |
| from asking to the change where pipelines are compiled | 8 to 133 | 184 to 261 |
| the longest turn meanwhile | 0.9 | 1.4 |
| the turn that changes, the first to that scale | 0.3 to 1.1, 5.5 | 1.3 to 3.1, 12.3 |
| a change back: two frames | 16 | 33 |
