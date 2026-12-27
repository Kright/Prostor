# I want X: look there

By words that a maker of a game would use. `app` is a `ProstorApp`; a first program and the `build.sbt` of a project are in `README.md`. The lines are compiled by `ReadmeSuite` of `examples/small`; cameras are in the package `engine.camera`, handles in `engine.handle`, panels in `engine.panel`.
**A name lies in the package of its module**, `me.kright.prostor.model.*` and so `engine`, `light`, `sky`, `scene`, `view`, `smoke`, `tone`; points and vectors in `me.kright.gametools.pga3d.*`, keys in `org.lwjgl.glfw.GLFW.*`. `prostor-tracks`, `prostor-stars` and `prostor-remote` are libraries beside `prostor-engine`, a line of `build.sbt` each.
**y is up, z ahead, x to the left**; metres, radians, seconds.
**Something is wrong or slow: `docs/faults.md`.** A `README.md` is for who uses a module; `DESIGN.md` beside it, for who changes it, is not needed for a game.

| I want | A line of it | More |
|---|---|---|
| **a model from a file**, glTF or glb | `val car = app.load(Path.of("car.glb"))` | [`engine/README.md`, 3](../engine/README.md#3-the-scene-and-its-models) |
| **a yard from a file** that an editor writes, or a hand | `app.stand(Layout.read(Path.of("yard.jsonl")))` | `scenefile/README.md`; [`engine/README.md`, 3](../engine/README.md#3-the-scene-and-its-models) |
| a model made in code: box, post, ball, pane | `app.build("post")(Model(SolidMesh.cone("post", radius = 0.1, toRadius = 0.05, y = 0, toY = 3), iron))` | `model/README.md` |
| **files of a format of my own**, opened by their path as glTF is, in the editor too | `new ProstorApp("Drive", 1280, 720, readers = ArraySeq(boxes))`, `boxes` being a `ModelReader` for an ending | [`loading/README.md`, "A format of your own"](../loading/README.md#a-format-of-your-own); [`examples/editor/README.md`, 5](../examples/editor/README.md#5-with-a-format-of-your-own) |
| one part of such a file, or a model that is long to make in code, prepared once | `app.load(ModelSource("body", version = 1, file)(files => read(files.read(file))))` | [`import/README.md`, "A reader of your own"](../import/README.md#a-reader-of-your-own) |
| **a ground** of hills | `val hills = HeightMap.around(half = 3200, cell = 10)((x, z) => 40 * Math.sin(x / 300) * Math.sin(z / 200))`, `hills.tiles("land")`, `hills.height(x, z)` | [`model/README.md`, "A ground"](../model/README.md#a-ground) |
| the look of it: grass, rock and sand by height and slope | `types = ArraySeq(GroundMaterial.ground)`; by vertices `mesh.colored((place, normal) => color)` | `GroundMaterial` of the example `islands` |
| **a sea**, with waves, shallows and foam at the shore | `types = ArraySeq(SeaMaterial.sea)`, `SeaMaterial.water(hills, half = 3200)` | copy `SeaMaterial` of the example `islands`: it is no part of the engine |
| a wall, a ramp, a ball by its size alone, standing on the ground | `SolidShape.Box.mesh("wall", Pga3dVector(12, 2.4, 0.3))` | `model/README.md`; in a yard from a file, `scenefile/README.md` |
| a hull, a wing, a torus: a skin over outlines | `SolidMesh.loft("hull", outlines)` | `model/README.md` |
| to put it somewhere | `app.scene.move(car.root, Placement.at(x, 0, z, yaw))` | [`engine/README.md`, 3](../engine/README.md#3-the-scene-and-its-models) |
| a thing that flies: yaw, pitch and bank; a camera that looks at something | `Placement.at(x, 90, z, yaw, pitch = 0.1, bank = 0.3)`, `Placement.looking(from, to)` | `.pose` of it is for `app.look` |
| **wheels, a steering wheel, doors** that turn | `car.turn("wheel_fl", yaw = steer, forwards = rolled)` | [`engine/README.md`, 3](../engine/README.md#3-the-scene-and-its-models) |
| a forest, a thousand of one kind | `app.load(Path.of("tree.glb"), places)` | [`scene/README.md`, 1](../scene/README.md#1-what-a-program-writes) |
| **a world larger than the memory** | `app.world.add(WorldPart("tile 7", box, PartFile(Path.of("tile-7.glb"))))`, then `app.world.follow(viewpoint)` in each frame | [`engine/README.md`, 3](../engine/README.md#3-the-scene-and-its-models); `loading/README.md` |
| to hide a thing | `app.scene.show(car.root, isShown = false)` | [`scene/README.md`, 1](../scene/README.md#1-what-a-program-writes) |
| another colour, a thing that glows | `app.scene.change(car.model.nn.material("paint"), blue)` | [`scene/README.md`, 1](../scene/README.md#1-what-a-program-writes) and 3 |
| **loading**, how far it is | `panel.draw(isAlone = !car.isLoaded)` of a `LoadingPanel` | [`engine/README.md`, 3](../engine/README.md#3-the-scene-and-its-models) |
| a first start that is short, or no halt later: when shaders are compiled | `new ProstorApp("Drive", 1280, 720, compiling = ShaderCompiling.Beforehand, needs = VulkanNeeds(pipelineFolder = folder))` | [`engine/README.md`, 3](../engine/README.md#3-the-scene-and-its-models) |
| **keys**, the mouse | `app.input.wasPressed(GLFW_KEY_R)`, `app.input.isDown(GLFW_KEY_W)` | [`engine/README.md`, 2](../engine/README.md#2-the-loop) |
| a wheel, pedals, a gamepad | `app.input.controllers` | [`glfw/README.md`, "Controllers"](../glfw/README.md#controllers) |
| steps of physics that do not depend on frames | `physics.advance(app.dt)(step())` of a `FixedStep` | [`engine/README.md`, 2](../engine/README.md#2-the-loop); the physics itself is not here: KrightGameTools |
| **to move, turn and scale a thing by the mouse** | `if (handles.follow(box.places(0), viewpoint, app.input)) app.scene.move(box, handles.place)` of a `PlaceHandles` | [`engine/README.md`, 2](../engine/README.md#2-the-loop); the example `handles` |
| the same by G, R and S and a number, as in Blender | `handles.byKeys = true` | [`engine/README.md`, 2](../engine/README.md#2-the-loop), several things too; the example `handles` |
| **a camera** to fly with | `camera.fly(app.input, app.dt)` of a `FlyingCamera`; without a button `new FlyingCamera(from, holdsMouse = true)`; for one behind a car or a plane, turned by the mouse and brought nearer by the wheel, `new ChaseCamera(nearest = 3, usual = 5, farthest = 40)` | [`engine/README.md`, 2](../engine/README.md#2-the-loop); one that comes back by itself: `examples/drift` |
| a camera that goes round a thing, as in Blender, with perspective or without | `camera.follow(app.input, app.dt, app.height)` of an `OrbitCamera`, `app.look(camera)` | [`engine/README.md`, 2](../engine/README.md#2-the-loop); the example `viewer` |
| the axes in the corner by which that camera is turned, for a viewer | `axes.follow()`, `axes.draw()` of an `OrbitAxes` | [`engine/README.md`, 2](../engine/README.md#2-the-loop); the example `viewer` |
| metres to be seen on the ground while something is built | `app.floorGrid.isShown = true` | `engine/DESIGN.md`, 6; the example `viewer`, G |
| **text on the screen**, a counter, a HUD | `app.text.line("3 of 10", y = 0.1)` between `nextFrame` and `draw` | `text/README.md` |
| a mark over a thing of the world | `val mark = app.onDisplay(viewpoint, to)`, `if (mark != null) app.text.line("120 m", mark.x, mark.y, display = mark.display)` | null behind the viewer; at the edge for what is beside the picture |
| a menu, a panel with buttons | `ImGui.button("Start")` between `nextFrame` and `draw`, with `panels = true` of `ProstorApp`; `app.input.needsPointer = true` lets a held mouse go for it | `imgui/README.md` |
| **an hour of the day**, a sunset | `sky.heavens = Heavens.over(latitude, dayOfYear = 172, solarHour = 20)` of an `EarthSky` given as `environment`; one that goes on, and that F1 turns: `new SkyClock(latitude, dayOfYear = 172, solarHour = 20, pace = 60)` | [`engine/README.md`, 5](../engine/README.md#5-the-sky-the-light-the-eye) |
| **clouds**, wind | `sky.clouds = Clouds(cover = 0.6)`, if it was made with `clouds`, and `sky.advance(app.dt)` in each frame; one flies into them and over them with nothing more | [`sky/README.md`, "Clouds and weather"](../sky/README.md#clouds-and-weather) |
| **stars**, the face of the moon | `new EarthSky(heavens, clouds = Clouds(), stars = BrightStars.load(), moonMap = MoonFace.load())`; `sky.twinkle = 0` for stars that stand still | the module `prostor-stars` beside `prostor-engine`: [`engine/README.md`, 5](../engine/README.md#5-the-sky-the-light-the-eye); `stars/README.md` |
| the picture to follow the light, glare | `eye.follow()` of an `AppEye`, in each frame | [`engine/README.md`, 5](../engine/README.md#5-the-sky-the-light-the-eye) |
| **a cut**: start anew, another place or hour | `eye.jump()` | [`engine/README.md`, 5](../engine/README.md#5-the-sky-the-light-the-eye) |
| **a sunny road seen from a dark cabin** that is not burnt out | `app.settings = app.settings.copy(eye = app.settings.eye.copy(brightBias = 1))` by day, 0 by night | [`tone/README.md`, "What to know"](../tone/README.md#what-to-know) |
| **clouds or snow in the sun** that are less white | `app.settings = app.settings.copy(eye = app.settings.eye.copy(highlightsFrom = 0.3))` | [`tone/README.md`, "What to know"](../tone/README.md#what-to-know) |
| **a night with lamps** that is not burnt out | `app.settings = app.settings.copy(eye = app.settings.eye.copy(leastNits = 1), border = 64)` | [`light/README.md`, 1](../light/README.md#1-what-a-program-writes) |
| **a lamp**, a lantern, headlights | `app.lights.add(lantern, post.root, "lamp")`; of a scene file: Shift+A, `lamp`, in the editor, `yard.lamp(name)` in the game | without a node `app.lights.add(lantern, place)`; [`light/README.md`, 1](../light/README.md#1-what-a-program-writes); `scenefile/README.md` |
| shadows of the sun and of lamps | nothing: they are there | [`light/README.md`, 1](../light/README.md#1-what-a-program-writes) and 4 |
| a dry road by headlamps | `Material("asphalt", baseColor = LinearColor(0.08, 0.08, 0.08), roughness = 0.9, diffuseRoughness = 0.9)` | `model/README.md` |
| leaves and grass that a low sun shines through; upright cards of which one of two is black | `leaf.copy(diffuseTransmission = 0.5, doubleSided = true)` | `model/README.md`, Materials |
| a cabin whose black plastic does not mirror the sky | `plastic.copy(specular = 0.2)`; with 0 nothing is looked up, which is cheaper | `model/README.md`, Materials |
| a slide, a stained glass, a disco ball; the rainbow at the edge of a low beam | `Beam.around(spots, side = 513, color = hues)`; `val lens = new ProjectorLens(lowBeam)`, `Beam.picture(lens.candela, width = 1.4, height = 0.5, columns = 1024, color = lens.color)` | [`light/README.md`, 2](../light/README.md#2-lamps) |
| a lamp that casts no shadow; finer ones by the headlamps of the player | `lamp.castsShadow = false`, `lamp.mapScale = 2` | [`light/README.md`, 2](../light/README.md#2-lamps) |
| a night without shadows of the moon, as a switch for a player | `light.copy(sun = SunShadows(leastLux = 1))`, with 0 they are back | [`light/README.md`, 4](../light/README.md#4-settings) |
| other shadows: their reach, edges, sharpness in a cabin | `app.settings = app.settings.copy(light = light)` | [`light/README.md`, 4](../light/README.md#4-settings) |
| edges of shadows as wide as the sun makes them | `app.settings = app.settings.copy(light = app.settings.light.withFilter(ShadowFilter.Penumbra))` | [`light/README.md`, 4](../light/README.md#4-settings) |
| a camera at the back of the car, its picture with the shadows of the main one | `Viewpoint(rear, small).withOriginOf(viewpoint)`, `app.lights.drawn` | [`light/README.md`, 3](../light/README.md#3-a-second-picture-from-about-the-same-place) |
| corners and the ground under things to be darker, ambient occlusion | there is none | light is computed as it is drawn: one from the screen would differ between displays and flicker, one baked would not move. So the light of the sky reaches under a car and into a tunnel. An occlusion map of a model is used. `docs/decisions.md`, 23 |
| **a mirror**, flat or bent | `MirrorMaterial(silver)` as the material of its glass | [`scene/README.md`, 4](../scene/README.md#4-mirrors) |
| a driver who sets a mirror that fills its housing | `app.scene.mirrors.turn(mirror, turn)`: the mesh stays | the same |
| mirrors for a weak card: a limit of their pixels, none for the small ones of other cars | `app.scene.mirrors.longestSide = 1024`, `app.scene.mirrors.fade = MirrorFade(gone = 16, whole = 32)` | the same |
| **reflections** on the bodies of cars | `RayMaterial(paint)`, with `hasRays = true` of `ProstorApp` | `raytracing/README.md` |
| **smoke**, dust, steam | `smoke.source(SmokeKind.dust)` of a `Smoke` around the sky | `smoke/README.md` |
| **tracks of tyres**, black, wet, of dust | `wheelTrack.touch(contact, normal, width = 0.2, strength = slip)`, `rubber.advance(app.dt)` | `tracks/README.md` |
| **weather**: haze, fog | `sky.planet = Planet.earth.foggy(visibility = 150, scaleHeight = 30)` | `sky/README.md`; there is no rain and no snow |
| **a trail behind a plane**, smoke seen 1.5 km away | `smoke.settings = SmokeSettings(farthest = 1500)`, a kind that is little stirred: `turbulence = 0.2` | `smoke/README.md` |
| a flag, a mesh of each frame | a `LiveMesh` | [`scene/README.md`, 5](../scene/README.md#5-what-moves) |
| grass, small signs and debris that end at a distance, softly | `app.scene.lod(grass.root, NodeLod(end = 150))` | [`scene/README.md`, 2](../scene/README.md#2-versions-and-distances) |
| versions made by hand, at distances tuned by eye | `Mesh.ofVersions("stand", near -> 0, far -> 0.1)`, `app.scene.lod(stand.root, NodeLod(distances = ArraySeq(120)))` | the same |
| **versions made by an author**, with other meshes and materials | `app.scene.lod(house, NodeLod(distances = ArraySeq(120), childrenAreVersions = true))`, near and far below `house` | the same |
| a far backdrop that is there from a distance on | `app.scene.lod(ridge.root, NodeLod(begin = 900))` | the same |
| one dense mesh around the eye or a step away, whose parts are mostly unseen | `hasMeshlets = true` of `ProstorApp` | `docs/meshlets.md` |
| no coarser versions of one mesh, or fewer | `MeshPart(sign, paint, limits = LodLimits(most = 1))` | `import/README.md`; from Blender `gltf/README.md`, `prostor_lods` |
| one car finer than the rest, a wood coarser | `app.scene.lod(car.root, NodeLod(detail = 4))` | [`scene/README.md`, 2](../scene/README.md#2-versions-and-distances); `fixVersion(node, 0)` for the finest always |
| an arm, a spring, a suspension: a mesh bent by bones | `mesh.onBones(0, 1)(point => point.x)`, `car.bend(bones)` | [`scene/README.md`, 5](../scene/README.md#5-what-moves) |
| a line in the world, to see a number | `app.lines.add(from, to, LineColor.red)` | [`view/README.md`, "Lines"](../view/README.md#lines) |
| **three monitors**, a triple screen | nothing: F11 twice with `inspector = true`, or `app.monitors.spread = WindowSpread.Three`; a panel for the player, `AppPanel.Monitors`, with the field of view | `monitors/README.md`, also without `ProstorApp` |
| other displays | `app.look(head, Displays.row(2, width = 0.6, height = 0.34, distance = 0.7))` | [`engine/README.md`, 4](../engine/README.md#4-displays-and-windows) |
| full screen | `app.monitors.spread = WindowSpread.Monitor`, F11 | the same |
| **settings** of a player, kept from run to run | `val file = new SettingsFile(new UserFolders("drive").config.resolve("settings.txt"))`, `file.saved`, `file.save(app.settings)` | [`engine/README.md`, 6](../engine/README.md#6-settings-of-a-player) |
| a checkbox for the validation of Vulkan, which must not stop the next start | `VulkanInstance.refusal(VulkanValidation.Core)`: null, or why this machine cannot | `vulkan/README.md`, Device |
| the frames a second and what they cost, on the screen of a game | `new AppPace(app)`, then `pace.draw()` in each turn | [`engine/README.md`, 2](../engine/README.md#2-the-loop) |
| to know what a frame costs, and why it is slow | `inspector = true` of `ProstorApp`, then F1 | [`docs/faults.md`, 4](faults.md#4-the-frame-is-slow) |
| to see what is dear or wrong: overdraw, triangles smaller than a pixel, versions, normals, maps of shadows, rays | `app.view = SceneView.Overdraw`, or the panel of the scene under F1 | `docs/faults.md` |
| to see which lamps hold a map of shadows, and where it looks; the levels of the sun; what is hidden by other things | `app.marks.lamps = true`, or the same panel | [`docs/faults.md`, 2](faults.md#2-views-and-lines); [`light/README.md`, 5](../light/README.md#5-when-a-budget-is-short) |
| to know why a thing is not seen | `app.explain(car.root)` | [`docs/faults.md`, 3](faults.md#3-the-picture-is-wrong) |
| **to put models into a scene by mouse and keys**, as in Blender, and read it in a game; to build a street in the rough of boxes, ramps and balls | the editor, a program of its own | `sbt "editor/run yard.jsonl --models props"`, or files thrown onto its window: `examples/editor/README.md` |
| **an agent that builds a scene with me**, by MCP | the editor, a program of its own | `sbt "editor/run yard.jsonl --remote"`: [`examples/editor/README.md`, 4](../examples/editor/README.md#4-an-agent-beside-you) |
| to see a model as the engine draws it: its size, versions, materials, memory, what was left out of its file | the editor, a program of its own | `sbt "editor/run car.glb"`: `examples/editor/README.md` |
| a model **exported from Blender again seen at once**, while the game runs | `yard.readChanged()` of `app.stand`, in the loop | [`scenefile/README.md`, 3](../scenefile/README.md#3-in-a-scene) |
| to know **what is under the mouse**, or in the sights; what is behind it | `app.pick(app.input.x, app.input.y)` | [`scene/README.md`, 6](../scene/README.md#6-what-is-under-the-mouse-why-is-it-not-seen-what-is-dear) |
| **an agent that looks at my program and finds what is wrong**, by MCP | `app.scope(new RemoteServer(app))`, `remote.answer()` after each `draw` | `remote/README.md` |
| **a screenshot** | `app.savePng(Path.of("won.png"))` after a `draw`; F12 with the inspector | [`engine/README.md`, 1](../engine/README.md#1-a-program) |
| **the pixels of a frame in memory**, to compare or to send, with the panels or without | `app.shownPixels(hasOverlay = false)`, then its `await()` | [`engine/README.md`, 1](../engine/README.md#1-a-program) |
| **how bright the sky, a road, a lamp were**: the light of a frame in cd/m², for an EXR beside its png | `app.hdrPixels()`, then its `await()` | [`engine/README.md`, 1](../engine/README.md#1-a-program) |
| a run without a window, a test of a game | `HeadlessRun.of(options)`, `new HeadlessRun(frames = 60)` | [`engine/README.md`, 1](../engine/README.md#1-a-program) |
| **a test of the whole program with its windows and menus** that nobody sees, on the machine of somebody who works | `new ProstorApp("test", 1280, 720, hasDesktop = false)` | [`engine/README.md`, 1](../engine/README.md#1-a-program) |
| options of my own beside those of a run | `val (run, own) = HeadlessRun.split(options)` | [`engine/README.md`, 1](../engine/README.md#1-a-program) |
| a shader, a material of my own | `types = ArraySeq(wetRoad)` of `ProstorApp` | [`engine/README.md`, 3](../engine/README.md#3-the-scene-and-its-models); [`scene/README.md`, 3](../scene/README.md#3-materials) |
| to draw something myself | `app.draw(viewpoint)(list => pass.draw(list))` | [`engine/README.md`, 1](../engine/README.md#1-a-program); `view/README.md` |
| sound | not built | a library of your choice, beside the engine |
