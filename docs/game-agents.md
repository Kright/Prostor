# For an agent that writes a game with Prostor

You have a game in a repository of its own, and the engine is a line in its `build.sbt`. Copy the piece below into the `AGENTS.md` of the game, so that the next agent begins where you do.
An empty repository begins with the `build.sbt` and the program of [`README.md`, "The first program"](../README.md#the-first-program); [`guide.md`](guide.md) goes on from there.

```markdown
## Prostor, the graphics engine
- **It comes from the snapshots of Maven Central**, `0.1.0-SNAPSHOT`, which change under their name. If a call is gone overnight, that is why; how to stay on one state: its `README.md`, "Where the engine is taken from".
- **Its documents**: https://github.com/Kright/Prostor, at the version of `build.sbt`; the jars have none. A clone beside the game is best, to read and to search: a class lies in a file of its name. Change nothing there.
- **Read** its `README.md`, then `docs/wishes.md`: "I want X", the line of code, the `README.md` of the module that tells more. No `DESIGN.md` is needed for a game.
- **Look at your work after each change**: `sbt "run --headless 60 --png target/look.png"` opens no window; open the file and look. `--png target/look --every 20` keeps more frames, `--explain <node>` says why a thing is seen or not,
  `--pixel <x>,<y>` its light, `--report` the times. Keys are pressed by `HeadlessRun.split(options, script = …)`. Two runs on one card are the same to the bit, but for 1 of 255 in a few pixels of a scene of tens of thousands of things: a picture is a test.
- **Wrong or slow**: `docs/faults.md`, from what is seen to what is opened.
- **Ask the running game by MCP**: what it draws, why a thing is not seen, what a frame costs, a picture from any place; settings change while it runs. It is a module of its own, `prostor-remote`, and shut until the game opens it. Do so at the start of the work, behind an option `--remote`:
  `libraryDependencies += "me.kright" %% "prostor-remote" % …`, `app.scope(new RemoteServer(app))` before the loop, `remote.answer()` after each `draw`; your person types once `claude mcp add --scope user --transport http prostor http://127.0.0.1:21767/mcp`. The whole of it: `remote/README.md`.
- **Traps**
  - y is up, z ahead, **x to the left**: for who looks along z, to the right is to smaller x. Cameras and lamps too look along +z of their pose, not along -z as in Godot or three.js. Metres, radians, seconds.
  - An evening, a night, a room are black without an `AppEye` and its `follow()` in each turn: the exposure is that of noon. Lit things burnt to white by night: `leastNits` of `app.settings.eye`.
  - Light is in lux, candela and cd/m²: an `emission` of 1 is black by day, a lantern has thousands.
  - One `app.draw` in each turn of the loop, nothing long in it: `app.load` and `app.work` go beside it.
  - Make meshes, materials and lamps once, then `app.scene.move`. The same mesh many times is one `add` with places.
  - Physics are not in the engine; sound is a library beside it, `prostor-sound`, with a head for headphones, shadows and echoes of walls in `prostor-acoustics`, and engines, gears, tyres and the wind in `prostor-voices`.
- **The engine lacks something**: `CONTRIBUTING.md` there. What any game could want, suggest to your person as a pull request to the engine; prepare it if they like, open it only by their word. What this game alone needs stays here: materials, shaders and passes of its own.
```
