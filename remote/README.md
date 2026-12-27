# prostor-remote

**An agent asks a running program what it draws and why**, by the [Model Context Protocol](https://modelcontextprotocol.io): it looks at the picture, at the scene from any place, at any image of the frame, and is told in
words why a thing is not seen. The program speaks MCP itself, there is nothing to install beside it. How it is made, who is kept out and how: `DESIGN.md`.

## To open the door
**It is built in and shut; three steps open it.**

**1. A line in `build.sbt`**, for the module is no part of `prostor-engine`:
```sbt
libraryDependencies += "me.kright" %% "prostor-remote" % "0.1.0-SNAPSHOT"
```
**2. Two lines in the program**, here in the first one of the front page, behind an option `--remote`:
```scala
import me.kright.prostor.remote.RemoteServer

@main def hello(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  Using.resource(new ProstorApp("Hello", 1280, 720, run))(playHello(_, isRemote = own.contains("--remote")))
}

def playHello(app: ProstorApp, isRemote: Boolean): Unit = {
  val remote = if (isRemote) app.scope(new RemoteServer(app)) else null
  // the models and the camera
  while (app.nextFrame()) {
    // what moves
    app.draw(app.look(camera.pose))
    if (remote != null) remote.answer()
  }
}
```
**3. A line in the shell**, once on this computer for all programs:
```
claude mcp add --scope user --transport http prostor http://127.0.0.1:21767/mcp
```
Start the program, `sbt "run --remote"`, then Claude Code, and ask: "look at the running program, why is the box not seen?" The program has to run while it is asked.

With what an agent is to know of the program:
```scala
val remote = app.scope(new RemoteServer(app, port, about = "a race on a wet road; the cars are `car 1` to `car 8`"))
```
```scala
app.draw(app.look(camera.pose))
remote.answer()                                              // after the draw
```
```scala signatures
new RemoteServer(app, port = RemoteServer.usualPort, about = "", beginS = 10, answerS = 30)
remote.answer(waitS = if (app.headless == null) 0 else 0.1)    // s to stand still for a question: a run without a window is held back by nothing else. 0 for a test that turns by itself
remote.address: String | Null                                  // null without a door
remote.command: String | Null                                  // the line for Claude Code, `claude mcp add …`
```
**There is no door until a program makes one**: put it behind an option of your own, as `sbt "viewer/run model.glb --remote"` does, and the editor, where an agent builds too (`examples/editor/README.md`, 4), by a tick in a menu. `about` is what an agent reads first: what is to be seen, how the nodes are called.
**`close()` shuts it while the program goes on**: who waits is told so, the port is free, and a new `RemoteServer` opens it again. It takes a second at most, on the thread of the loop.

**A client is told once**, for the port is always the same; the program prints the line at its start. Without `--scope user` Claude Code knows it only in the folder where it was typed. Any other client: POST to the address; the revision 2026-07-28 of MCP and those from 2025-03-26 on.

**Who can ask: any program of this machine**, without a password; no other machine, and no page in a browser.

## What can be asked
| Tool | Gives |
|---|---|
| `picture` | what the window shows now, or a part of it. With `node`, `from`, `to`, `fov`: the scene from any other place, the window shows nothing of it. With `view`: one of the `SceneView`, with what its colours mean. With `stops`: brighter, to see into the dark |
| `pixel`, `pick` | the light of a pixel in cd/m², how far and where it is; the things there, from front to back |
| `nodes`, `explain`, `counts` | what stands in the scene; why a thing is not seen; what is dear |
| `frame`, `image` | the times and what each pass reads and leaves; any image, its least and greatest number, **where the first infinity or `nan` is** |
| `settings` | the lines of `AppSettings.text`, read or changed until the program ends; the answer has the lines that put them back. **A program that keeps its settings, `file.save(app.settings)`, keeps such a change too**: put it back |

`docs/faults.md` is the way of thinking they lead along; an agent gets it in short when it connects. To find a fault by hand: `explain` what is missing, `picture` with `node` where it should be.

## A tool of your own
```scala
val x = RemoteParameter.number("x", "metres to the right of the start", -100, 100, isRequired = true)
remote.add(RemoteTool("place_car", "Puts the first car x metres from the start, standing still. Answers where it is.", ArraySeq(x), changes = true) { asked =>
  app.scene.move(car, Placement.at(asked(x), 0, 6))
  RemoteAnswer(s"it is at ${asked(x)} 0 6")
})
```
`RemoteReadmeSuite` compiles and runs it.
```scala signatures
RemoteParameter.text(name, about, isRequired = false)
RemoteParameter.choice(name, about, values, isRequired = false)
RemoteParameter.whole(name, about, least, most, isRequired = false)
RemoteParameter.point(name, about, isRequired = false)         // [x, y, z] in metres
RemoteParameter.area(name, about, isRequired = false)          // [x, y, width, height] in pixels
RemoteAnswer(text, pictures = ArraySeq.empty)
new RemotePicture(width, height, rgba)                         // four bytes a pixel, rows from the top
```
- It runs on the thread of the loop, between two frames, so it may do with the scene what the program does. **What it throws is told to who asks**, and the program goes on: say in it what is right, not only what is wrong.
- Of the last frame: `app.isDrawing`, whether a window shows it, `app.isSceneDrawn`, whether there is a scene in it to ask about, `app.shownEyes`, where from; `app.beginPick` and `app.beginCount` wait for nobody.
- What takes longer than a part of a frame is a `RemoteAnswering`: `poll()` is asked once a turn and never waits. `RemoteAnswer.beside` makes the text or the picture on another thread.
- **Whoever asks may do all that the tools do.** Those of the engine run no code and take no path of a file; leave it so. `changes = true` lets a client ask its user first.

## What it costs
Nobody asks: 0.3 µs a turn, no garbage. RTX 4080, 2560×1440, 2000 things, with other load on the machine:

| | holds up one frame, usually, ms | the answer, ms |
|---|---|---|
| `picture` of the window; a part of it | 0.8; 0.5 | 147; 23, most of it the png, beside the loop |
| `picture` from another place, 1280×720 | 7, up to 100 for the first | 100 |
| `pixel`, `pick`, `explain`, `counts`, `frame` | 1 to 6 | 5 to 10 |
| `image` of 2560×1440 | 6 | 207 |

One question is answered at a time and one piece of it a turn; 16 may wait.

## Traps
- **"The program has not come to its questions"**: `answer()` is not in the loop, or the program loads before its loop, or a debugger holds it. Who asks waits `beginS` for it, never for ever, and is told in which line the loop stands.
- After `beginS + answerS` a question is given up and not answered later. A minimized window draws nothing, so pictures of the next frame do not come.
- A picture from another place has no passes of the program's own, no text, no panels and no glare; that of the window has them all.
- `app.marks` and the notes of a model have no tool of their own: the notes are in `explain`.
- **A second program at the same time runs without a door** and says so: the client goes on asking the first. For both, give one another `port`, and the client a second address; 0 takes any that is free. A door that was not had is not tried again.
