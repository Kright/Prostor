# From an empty folder to a small scene

For who has never seen the engine. At the end there is a yard at evening: lanterns light up as the sun goes down, and a box jumps between them. Each step adds some lines to the program of the step before. The whole of it is one file of some 70 lines, [`Evening.scala`](../examples/small/src/main/scala/me/kright/prostor/examples/Evening.scala), and a test compiles and runs it.

![the yard at evening](pictures/evening.jpg)

Metres, seconds, radians. **y is up, z is ahead, x is to the left.** Light is in the units of physics: lux, candela, cd/m².

## 1. A window with a box
You need JDK 25, sbt and a driver of Vulkan 1.3. Where the engine itself is taken from: [`README.md`](../README.md#where-the-engine-is-taken-from).

```
mygame/
  build.sbt                      the lines of "The first program" in README.md
  project/build.properties       sbt.version=… and the number that stands there too
  src/main/scala/Hello.scala     the program there
  models/                        for step 2
```
`sbt run` opens the window. W A S D fly, E and Q go up and down, Shift is ten times faster; hold the right button of the mouse to look around. The cross of the window ends it.

What the program is made of:
- `ProstorApp` is the window and all that is behind it. `Using.resource` closes it, and it closes what you have loaded.
- `app.build(name)(model)` puts a model made in code into the world. What it returns has a `root`, by which the thing is moved.
- `while (app.nextFrame())` is the loop, and it is yours. Each turn: read the keys, move things, **one** `app.draw`.

Now the evening: a second program in a file beside it, `Evening.scala`. `sbt "runMain mygame.evening"` starts it. It begins with
```scala
package mygame

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.light.{Beam, Lamp, LampColor}
import me.kright.prostor.model.*
import me.kright.prostor.sky.{Clouds, EarthSky, SkyClock}
import org.lwjgl.glfw.GLFW.*

import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.Using
```
where the package is yours, as in the first program, and has two methods: `evening`, which opens the window, in step 8, and
```scala
def playEvening(app: ProstorApp, sky: EarthSky, models: Path): Unit = {
```
into which all other lines go, before the loop or in it. First a floor, and a box that stands on its bottom:
```scala
val stone = Material("stone", baseColor = LinearColor(0.35, 0.33, 0.3), roughness = 0.8)
val paint = Material("paint", baseColor = LinearColor(0.8, 0.2, 0.04), roughness = 0.4)
app.build("floor")(Model(SolidMesh.box("floor", -30, -0.2, -30, 30, 0, 30), stone))
val box = app.build("box")(Model(SolidShape.Box.mesh("box", Pga3dVector(1, 1, 1)), paint))
```
Balls, cones, ramps, hills and hulls: [`model/README.md`](../model/README.md).

## 2. A model from a file
The engine reads glTF, `.glb` and `.gltf`; Blender exports it. For this yard take the lantern of the Khronos sample models. It is free for any use, CC0:
```
curl -L --create-dirs -o models/Lantern.glb https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/6927e3f720516e33929f0361d564a2c075f4b3d2/Models/Lantern/glTF-Binary/Lantern.glb
```
Six of them in two rows, by one call:
```scala
val posts = ArraySeq.tabulate(6)(i => Placement.at(if (i % 2 == 0) -3 else 3, 0, 5.0 * i, scale = 0.17))
val lanterns = app.load(models.resolve("Lantern.glb"), FlatArray.from(posts))
lanterns.onFailure(why => println(why.getMessage))
```
- `load` returns at once. Until the file is read a **magenta box** stands in its place, and it stays if the file cannot be read.
- Without `onFailure` a file that cannot be read ends the program with the reason.
- This model is 26 units high, so it is scaled. Yours should be in metres.
- To see how a model of yours comes in: `sbt "editor/run car.glb"` in the folder of the engine, [`examples/editor/README.md`](../examples/editor/README.md).

## 3. A camera
```scala
val camera = new FlyingCamera(Pga3dPoint(0.5, 1.7, -7))
```
and in the loop, before `draw`:
```scala
camera.fly(app.input, app.dt)
```
What is looked at goes last in the turn, `app.draw(app.look(camera.pose))`. The camera is only a helper: `app.look` takes any pose. `app.look(Placement.looking(from, to).pose)` looks from a point at a point. `OrbitCamera` goes round a thing as in Blender. Behind a car, on three monitors: [`engine/README.md`, 2](../engine/README.md#2-the-loop) and [4](../engine/README.md#4-displays-and-windows).

## 4. The sky and the hour
By default it is a clear noon. A real sky is given to the app when it is made:
```scala
val clock = new SkyClock(latitude = 0.84, dayOfYear = 172, solarHour = 19.5, pace = 120)
val sky = new EarthSky(clock, clouds = Clouds(cover = 0.4))
```
as `environment = sky` of `ProstorApp`: step 8 has the whole line. This is the 48th degree of latitude in June, half an hour before sunset, and two minutes pass in a second. An eye that gets used to the light goes before the loop:
```scala
val eye = new AppEye(app)
```
and in the loop
```scala
eye.follow()
sky.advance(app.dt)
```
Without the eye the picture has the exposure of noon, and **an evening is black**. The sun and the moon cast shadows by themselves. Haze, stars, clouds to fly through: [`sky/README.md`](../sky/README.md).

## 5. Lamps at night
A lamp belongs to a node of a model, here to the glass of the lantern, and stands wherever the model does:
```scala
val bulb = Lamp(Beam.point(candela = 900), LampColor.ofKelvin(2700))
val lamps = app.lights.add(bulb, lanterns.root, "LanternPole_Lantern")
```
They light up when the sun is low. In the loop:
```scala
lamps.factor = if (sky.heavens.sun.y < 0.05) 1 else 0
```
- They cast shadows and glow by themselves. If the name of the node is wrong, the error lists those there are.
- **What is lit is burnt to white?** The eye is used to the dark around. `EyeSettings(leastNits = 1)`, in step 8, is for a night with lamps.
- Headlamps, spots, coloured beams: [`light/README.md`](../light/README.md).

## 6. Keys, and things that move
```scala
val physics = new FixedStep(1.0 / 120)
var (x, y, z) = (0.0, 0.0, 0.0)
var rising = 0.0
var jumps = 0
```
In the loop the arrows push the box and the space bar makes it jump:
```scala
x += 4 * app.dt * app.input.axis(GLFW_KEY_LEFT, GLFW_KEY_RIGHT)
z += 4 * app.dt * app.input.axis(GLFW_KEY_UP, GLFW_KEY_DOWN)
if (app.input.wasPressed(GLFW_KEY_SPACE) && y == 0) {
  rising = 5
  jumps += 1
}
physics.advance(app.dt) {
  rising -= 9.8 * physics.step
  y = Math.max(0, y + rising * physics.step)
}
app.scene.move(box.root, Placement.at(x, y, z))
```
- `axis` is 1, -1 or 0 by two keys that are held, `isDown` one of them, `wasPressed` one that went down in this frame. The names of keys come by `import org.lwjgl.glfw.GLFW.*`.
- `app.dt` is the time of the frame. `FixedStep` runs physics in equal steps, whatever the frames are. **The engine has no physics of its own**: this is all there is here, and a real one is a library you choose.
- Wheels and doors turn by `car.turn("wheel_fl", yaw = steer)`. A click on a thing: `app.pick(app.input.x, app.input.y)`.

## 7. Text on the screen
```scala
app.text.line(s"jumps: $jumps", y = 0.08)
```
In each frame in which it is to be seen, between `nextFrame` and `draw`. Places and sizes are shares of the screen. More: [`text/README.md`](../text/README.md). Buttons and sliders are those of Dear ImGui: [`imgui/README.md`](../imgui/README.md).

## 8. Settings, and the whole start of the program
```scala
@main def evening(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val clock = new SkyClock(latitude = 0.84, dayOfYear = 172, solarHour = 19.5, pace = 120)
  val sky = new EarthSky(clock, clouds = Clouds(cover = 0.4))
  val file = new SettingsFile(Path.of("evening.txt"), usual = AppSettings(eye = EyeSettings(leastNits = 1), border = 64))
  if (file.refusal != null) println(file.refusal)
  val settings = if (run == null) file.saved else file.usual
  Using.resource(new ProstorApp("Evening", 1280, 720, run, inspector = true, environment = sky, startWith = _.nearest(settings))) { app =>
    playEvening(app, sky, models = Path.of(own.headOption.getOrElse("models")))
    if (run == null) {
      file.save(app.settings)
      if (file.refusal != null) println(file.refusal)
    }
  }
}
```
- `inspector = true` gives **F1**, panels with the times of the frame, the memory, all settings, the scene and the sky: drag the hour there. F2 is the graph of the frame, F11 full screen, F12 saves a picture.
- What the player changes under F1 is kept in `evening.txt`. The file has only what differs from `usual`. What is wrong with it stops nothing: `refusal` tells.
- In code: `app.settings = app.settings.copy(samples = 2)`, at any time. A slower card: `app.settings = app.limits.nearest(AppQuality.Light.of(app.settings))`. All of them: [`engine/README.md`, 6](../engine/README.md#6-settings-of-a-player).

## 9. A picture without a window
```
sbt "runMain mygame.evening --headless 1800 --png evening.png"
```
draws 1800 frames of 1/60 s, no window opens, and the last one is in the file. `--every 300 --png folder` keeps each 300th. Two runs on one card are the same to the bit (in a scene of tens of thousands of things a few pixels may differ by 1 of 255), so this is also how a game is tested, with keys pressed by a script: [`engine/README.md`, 1](../engine/README.md#1-a-program).
An agent that writes a game sees its work in this way; `--report` tells the times and the counts. It can look into a running program too: [`remote/README.md`](../remote/README.md).

## 10. When something is wrong
[`docs/faults.md`](faults.md) goes from what is seen to what to open. What a beginner meets most:

| | |
|---|---|
| all is black | the first two seconds are, while shaders are made. Else it is dark and there is no `AppEye` |
| a magenta box | the model is not read yet, or could not be: `onFailure` |
| a thing is not there | `println(app.explain(box.root))` says why, in words |
| `nextFrame` complains | each turn needs one `app.draw`, also when there is nothing to see |
| `UnsatisfiedLinkError` of ImGui | `panels = true` or `inspector = true` of `ProstorApp` |
| short halts | is it started with `-XX:+UseZGC`? `sbt run` does it only by `javaOptions` and `run / fork := true` |
| the frame is slow | F1, then [`docs/faults.md`, 4](faults.md#4-the-frame-is-slow) |

## 11. To give it to others
Without sbt the options of Java are yours to pass, for a library cannot choose what is chosen before it begins: `java --enable-native-access=ALL-UNNAMED -XX:+UseZGC -Xmx8g -XX:SoftMaxHeapSize=3g -cp …`.

| | |
|---|---|
| `--enable-native-access` | native libraries may be called: without it Java warns, and one day will refuse. `Enable-Native-Access: ALL-UNNAMED` in the manifest of the jar of `java -jar` is as good; the other three have nothing like it |
| `-XX:+UseZGC` | the collector of garbage whose pauses are under 0.1 ms. That of Java's own choice, G1, stops all threads for 5 to 75 ms, most of all while a world is loaded. A window without a collector named says so at its start; name any, `-XX:+UseG1GC` for one, and it does not |
| `-Xmx8g` | the most memory for objects of Java; images and meshes lie outside of it. With too little a thread waits for it, that of the loop too: `islands` wants 5 to 7 GB for some seconds of its loading |
| `-XX:SoftMaxHeapSize=3g` | what ZGC makes do with while it can; without it it grows towards the most |

One jar made of all others has `Multi-Release: true` in its manifest, or LWJGL falls back to `sun.misc.Unsafe`, of which Java warns too. It warns so of any library with a `lazy val` made by a Scala before 3.8.
The native libraries for Linux and Windows come with the engine; to leave one of them out: [`natives/README.md`](../natives/README.md). **For who has no Java**: `tools/demos` packs the examples so, for Linux and for Windows on one computer: the jars without the natives of the other system, a Java of four modules by `jlink`, 80 MB in all, and a file to start. Copy it and change its list of programs.

## Next
[`docs/wishes.md`](wishes.md): "I want X" and the line that does it. [`examples/README.md`](../examples/README.md): larger programs to copy from.
