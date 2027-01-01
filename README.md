# Prostor

**A lightweight graphics engine for AI agents: vibe-code a game or an app with an open world and get beautiful graphics right away.** Tell your agent what you want to see and give it [`docs/game-agents.md`](docs/game-agents.md): it begins there.

- **Made for:** Windows and Linux PC, Steam Deck.
- **Not there and never will be:** browsers and phones: the engine is low-level, right over Vulkan. **Currently no macOS.**

It is a library for the JVM over Vulkan 1.3. Your code has the loop, in Scala 3; the engine draws the world, from one line for a model to passes and shaders of your own.
It is **not** a whole game engine: it has no physics, sound is a library beside it, [`prostor-sound`](sound/README.md), with [a head for headphones, and walls that hide and echo](acoustics/README.md) and [engines, tyres and the wind](voices/README.md), and its editor builds scenes, not games. It is version 0.1: calls may still change.

**Its page**, with notes on how it is made: [kright.me/en/prostor](https://kright.me/en/prostor).

![A small plane over islands at sunset](docs/pictures/islands.jpg)
*The example `islands`: land, sea, woods and the plane are made in code, the clouds have a volume, the colours come from the hour and the air. **To see the engine, begin with it: `sbt islands/run`** ("Try it").*

[![Belgrade, a square with a ring of cars, old and new houses to the hills](docs/pictures/city.jpg)](examples/city/README.md)
*The example [`city`](examples/city/README.md): **any place of the Earth out of OpenStreetMap**, here Belgrade, `sbt "city/run at=belgrade"`. Houses, trees and cars are made in code. Map data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright); heights: [Terrain Tiles](https://github.com/tilezen/joerd/blob/master/docs/attribution.md) by Mapzen on AWS, of SRTM, 3DEP, EU-DEM and other sources.*

| | | |
|---|---|---|
| ![above the clouds](docs/pictures/clouds.jpg) | ![stars over a plane](docs/pictures/stars.jpg) | ![the shore in polished wings](docs/pictures/reflections.jpg) |
| **Clouds to fly through.** `islands`, Tab, "above the clouds" | **Real stars, by place and hour.** `islands`, Tab, "stars" | **Reflections by rays**, in polished metal. `islands`, Tab, "reflections" |
| ![a street at night](docs/pictures/night.jpg) | ![smoke of tyres](docs/pictures/drift.jpg) | ![the editor](docs/pictures/editor.jpg) |
| **Lamps with shadows, and rays.** `drift 23`, the street to the church | **Smoke of tyres** that the low sun shines through. `drift 19.5` | **The editor.** `editor/run examples/yard/blockout.jsonl` |

The whole commands are in "Try it". All pictures are frames of the engine, made smaller, without the frame of a window, and not touched otherwise. The roadster is a file of [`drift`](examples/drift/README.md); all else is made in code, the city by its map.

## Made to be used by agents
`docs/wishes.md` goes from a wish to a line of code, `docs/faults.md` from what looks wrong to its cause; their lines are compiled by tests. A game runs without a window into a PNG. Errors and `app.explain(node)` say in words what is wrong, scenes are files of text.
**MCP is built in**: an agent asks the running game what it draws and why, takes a picture from any place, changes settings. A line in `build.sbt` and two in the program open it: [`remote/README.md`](remote/README.md).
`docs/game-agents.md` has lines for the `AGENTS.md` of a game.

## What it can do
- **Models** of glTF, read beside the loop. Coarser versions for the distance are made by itself.
- **A sky by physics**: the hour, the day and the place on the Earth give the sun, the moon, the planets and the stars. Haze, fog, clouds with a volume and with shadows.
- **Light in real units**, and an eye that gets used to it: noon, dusk and a night of lamps in one program. Glare; HDR displays.
- **Shadows** of the sun, the moon and the lamps, in a street of a thousand lanterns too.
- **Mirrors**, flat and bent, and, on cards that can, **reflections by ray tracing**.
- **Smoke**, dust and steam that lamps shine into; **tracks** of tyres.
- **Large worlds**: places are `Double`, the GPU culls, parts of a world larger than the memory come and go.
- **Several displays**: three monitors in a row with their frames and angles, one picture over all of them.
- **A steady picture**: MSAA, no temporal filter, no noise.
- **Materials and shaders of your own**, changed while the program runs; settings too.
- **To see what is wrong**: times of each pass, a graph of the frame, `app.explain(node)`, which says why a thing is not seen.

What there is not: ambient occlusion, rain and snow, VR (planned), skins and animations of glTF (a program may bend a mesh by bones).

## What it wants
- **JDK 25**, Scala 3.9 or newer, sbt, and a driver of **Vulkan 1.3**. It is made to be called from Scala: the calls have default values, which Java does not see.
- **Linux or Windows**, with a card of NVIDIA or AMD, or a Steam Deck.
- On integrated graphics of Intel there may be faults in the picture.

| A frame, ms of the GPU, by day with shadows | RTX 4080 | RTX 4080, three monitors | GTX 1650 of a laptop, Windows | Steam Deck |
|---|---|---|---|---|
| a car on a street | 0.5 | | 2.3 | 4.0 |
| a road through a wood | 0.8 | 2.5 | 6.4 | 8.3 |
| a dense town | 0.2 | 1.1 | 1.1 | 2.6 |

One display is 1280×800, but for the car on a street 960×600; three are 7680×1440. The scenes `drive`, `street` and `town` of `bench`, four samples a pixel, 2026-12-24, on Windows 2026-12-26 (`scene/DESIGN.md`). What each thing costs is in the `README.md` of its module.

## The first program
```scala
package mygame

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.model.*

import scala.util.Using

@main def hello(options: String*): Unit = {
  Using.resource(new ProstorApp("Hello", 1280, 720, HeadlessRun.of(options)))(playHello)
}

def playHello(app: ProstorApp): Unit = {
  val stone = Material("stone", baseColor = LinearColor(0.35, 0.33, 0.3), roughness = 0.8)
  val paint = Material("paint", baseColor = LinearColor(0.8, 0.2, 0.04), roughness = 0.4)
  app.build("floor")(Model(SolidMesh.box("floor", -10, -0.2, -10, 10, 0, 10), stone))
  val box = app.build("box")(Model(SolidMesh.box("box", -0.5, -0.5, -0.5, 0.5, 0.5, 0.5), paint))
  val camera = new FlyingCamera(Pga3dPoint(0, 2, -5))
  camera.lookAt(Pga3dPoint(0, 0.8, 0))
  val eye = new AppEye(app)

  while (app.nextFrame()) {
    eye.follow()
    camera.fly(app.input, app.dt)
    app.scene.move(box.root, Placement.at(0, 1 + 0.2 * Math.sin(2 * app.time), 0, yaw = 0.6 + app.time))
    app.draw(app.look(camera.pose))
  }
}
```

**Units and axes.** Metres, radians, seconds. In the world y is up, and a thing that is not turned looks along +z, with its left side at +x, as models of glTF do; a camera, a car and a lamp alike.
In the space of a view, which only shaders and matrices see, x is to the right and ahead is -z, as in OpenGL.

**In a project of your own**, with sbt 1.13.2 (`sbt.version` in `project/build.properties`), all of `build.sbt` is
```scala
scalaVersion := "3.9.0"
resolvers += Resolver.sonatypeCentralSnapshots
libraryDependencies += "me.kright" %% "prostor-engine" % "0.1.0-SNAPSHOT"
// a JVM of its own: sbt has neither the main thread that windows need nor these options
run / fork := true
run / javaOptions ++= Seq("--enable-native-access=ALL-UNNAMED", "-XX:+UseZGC", "-Xmx8g", "-XX:SoftMaxHeapSize=3g")
```
Then `sbt run`, or `sbt "run --headless 60 --png hello.png"` for a picture without a window. The engine brings its native libraries, no line is needed for them.
Without sbt give Java the same options: `java --enable-native-access=ALL-UNNAMED -XX:+UseZGC -Xmx8g -XX:SoftMaxHeapSize=3g -cp …`. What each is for: [`docs/guide.md`, 11](docs/guide.md#11-to-give-it-to-others).

### Where the engine is taken from
From the snapshots of Maven Central: the line `resolvers` above is for them, and sbt fetches the rest. `0.1.0-SNAPSHOT` is renewed often under the same name, and calls may change with it. sbt looks for a newer one once a day, `COURSIER_TTL=0s sbt update` at once.

**To stay on one state of the engine, or to change it**, build it from source: `git clone https://github.com/Kright/Prostor`, and in that folder `sbt 'set ThisBuild / version := "0.1.0-mygame"' publishLocal`, half a minute, the first time some minutes. Then `0.1.0-mygame` is the version in your `build.sbt`.
`tools/library-trial` does it all in a folder of its own, with the lines above and the program of this page.

**Next: [`docs/guide.md`](docs/guide.md)**, from an empty folder to a yard with lanterns, a sunset, keys and text, step by step.

## Try it
In this folder, with sbt. The first start compiles the engine for some minutes.

**Begin with the plane**, `islands`: most of what the engine can do is in it, one press of Tab away. Then the car, then the editor.

| | What to look at | Keys |
|---|---|---|
| `sbt islands/run` | a flight over islands; **Tab** goes to noon, a sunset, the clouds, a village at dusk, the stars, and switches what makes each picture | the mouse steers, Shift and Ctrl the throttle, C a free camera, F1 all keys |
| `sbt drift/run` | a roadster at dusk in an old town, whose tyres smoke and leave tracks; windows light up as it grows dark; `"drift/run 13 0.8"` is noon under clouds, `23` a night | W, S, A D, the space bar locks the rear wheels, Shift is the clutch; the mouse and the wheel look round, C to the seat and aside, F1 all keys |
| `sbt "editor/run examples/yard/blockout.jsonl"` | a street of boxes and ramps with the car of `drift`, to be built further | menus at the top; a click chooses, G R S move, turn, scale, F3 finds a command |

F1 shows what a frame costs, in `islands` and `drift` F3. A model of yours: `sbt "viewer/run car.glb"`, the middle button goes round it, the right one turns the sun.
The other examples are small and technical, their code is worth more than their picture: [`examples/README.md`](examples/README.md).

## Where to read on
In this order, only as far as needed.

| | |
|---|---|
| [`docs/guide.md`](docs/guide.md) | the first scene, step by step |
| [`docs/wishes.md`](docs/wishes.md) | **"I want X: look there"**: text, a night with lamps, mirrors, smoke, loading, several displays; a line of code for each |
| [`docs/faults.md`](docs/faults.md) | **the picture is wrong, the frame is slow**: from what is seen to what is opened |
| [`engine/README.md`](engine/README.md) | the upper layer; its sections 1 to 3 are all that most games call |
| [`examples/README.md`](examples/README.md) | programs to run and to copy from, a folder each; `islands` is a whole game |
| [`examples/editor/README.md`](examples/editor/README.md) | to look at a model, to build a scene |
| [`region`](region/README.md), [`osm`](osm/README.md), [`scenery`](scenery/README.md) | **experimental**, calls may change: a piece of land as data, any place of the Earth as such data, and what draws it, `sbt "fly 50.0865,14.4114"` |
| `README.md` of a module | when a line of `wishes` leads there: [`model`](model/README.md), [`sky`](sky/README.md), [`scene`](scene/README.md), [`light`](light/README.md), [`smoke`](smoke/README.md), [`loading`](loading/README.md), [`tracks`](tracks/README.md), [`nature`](nature/README.md), [`tone`](tone/README.md), [`text`](text/README.md), [`view`](view/README.md) for shaders of your own |

**Not for who makes a game**: every `DESIGN.md`, `docs/decisions.md`, `docs/worlds.md` and `docs/meshlets.md`: they are for who changes the engine.
[`docs/architecture.md`](docs/architecture.md) tells how the modules lie, for who takes some of them without the rest; `AGENTS.md` and [`docs/code-style.md`](docs/code-style.md) are the rules for work on the engine itself.
**Something is missing?** [`CONTRIBUTING.md`](CONTRIBUTING.md).

## Philosophy of the engine and core principles
Numbers are measured, on an RTX 4080 if nothing else is said; how is told in the `DESIGN.md` of each module.

**Made for agents.** An agent can build a game with it, and a person can too.
- **Mistakes are seen at once.** A model that is missing is a magenta box, a pixel that came out as `nan` is magenta too; `app.explain(node)` says in words why a thing is not seen.
- **A picture is a test.** `--headless 60 --png look.png` draws without a window, and two runs on one card are the same to the bit; with tens of thousands of things a few pixels may differ by 1 of 255.
- **A running program answers questions** over MCP: a picture from any place, the light of a pixel in cd/m², the time of each pass, where the first `nan` of an image is (`remote/README.md`).
- Panels of imgui are built in, and `app.text.line("3 of 10")` writes over the picture.

**Light in real units.** Lux and candela; the sun, the moon, the planets and 9600 stars stand where they are at that date and place. An eye gets used to the light, so noon, a sunset and a night of lamps are right in one program.
A street of 1000 lamps takes 0.05 to 0.08 ms for their light at 2560×1440, 0.6 to 0.9 ms on a Steam Deck.

**Nothing is baked.** No lightmaps and no step that makes them: light is computed as it is drawn. Move a house or the sun, and light and shadows follow.

**A steady picture.** MSAA; no TAA, no upscaling, no denoiser. Rays are optional and for mirror-like reflections only, one a pixel and without noise.

**Several displays, natively.** Three monitors are three views of one frame, each with its own angle and with the frames of the monitors left out. A wood takes 2.5 ms at 7680×1440, 0.8 ms at 1280×800.
Shadows and levels of detail are made once for all views and mirrors. What lives in screen space and breaks at the seams, as SSR or a vignette, is not there. That is also right for VR, which is planned, but not there yet.

**Huge worlds.** Places are `Double`, and the GPU gets whole metres and the rest apart: a street moved 200 km from zero gives the same picture to the last bit, but for the texels of the sun's shadows, which lie elsewhere on the ground. Parts of a world come and go beside the loop.

**You pay for what you use.** Without a lamp nothing is made for lamps, and the shadows of a sun that stands still are not drawn again. Settings change while the program runs, MSAA and the size of shadows too; only a few are chosen at the start.

**A library, not a framework.** You write the loop. It is a pile of bricks: take `prostor-engine` with all of them, or a few, as `vulkan` and `scene`, and make a renderer of your own; any piece of the shaders can be replaced. No singletons with mutable state: all is opened and closed as an object.

**One simple way, done well.** Vulkan 1.3 through LWJGL, with no OpenGL or DirectX, no layer to hide them, and no hacks for the tiled rendering of phones and MacBooks.
HDR with pre-exposure, forward+ with a depth prepass, MSAA, bindless textures, reversed-z, culling and draws made by the GPU.
Scala 3 on the JVM, for simple code and easy threads. **The garbage collector is no trouble**: the longest pause of ZGC was 0.04 ms while a world was loaded, on a Steam Deck too; the usual collector, G1, stopped for 19 to 76 ms.
The maths is projective geometric algebra, by [KrightGameTools](https://github.com/Kright/KrightGameTools).

**The hardware in mind.** At least a Steam Deck or a laptop with a GPU of 4 GB; at its best a desktop card of 8 to 16 GB, such as a GeForce RTX 4080, and one to three displays.

## Licence
MIT, [`LICENSE`](LICENSE). What of others is in it, and the one file that a game ships for all of them: [`THIRD-PARTY.md`](THIRD-PARTY.md).
