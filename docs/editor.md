# The editor

A world editor, the example of a larger program, and the bricks it asks for. What is not built: section 6.
Times: RTX 4080, 2026-12-24, scenes `street` and `street-night` of `bench`, 1280×800, by a probe that is not kept, with other load on the machine.
## 1. What is done in it

**What it is for**: to see how models load, how the engine draws them and how a scene looks, and to put models into a scene. It is no replacement of Blender, where models are made.
**It must not hurt who is used to Blender**: the same keys and mouse, with the same words in panels. Where Blender has a key for what we have, it is that key; a key of Blender for what we do not have does nothing and says so.

**A person**, from a model to a scene:
1. `sbt "editor/run car.glb"`: the model on a slab under a sun, with its notes, triangles, versions, materials and memory. Exported from Blender again, it is read again, and the camera stays.
2. `sbt "editor/run yard.jsonl --models props"`: a scene. Without a word, and by Ctrl+N, it is a new one: a slab of 40 × 40 m in the morning. Shift+A lists shapes, then the models of the folder: the chosen one hangs under the mouse on whatever is there, ground, table or roof, and a click puts it. Or files are thrown from the desktop onto the window: they stand where they are let go.
   **A scene in the rough** is built of shapes alone: box, ramp, cylinder, cone, ball, and a plane, which is a thin box. Shift+A, "cube", a click with Ctrl, S X 12 Enter: a wall of 12 m.
3. Choose, move, turn, scale, copy, hide, by the keys below or by the handles. Numbers are in the panel N.
4. A lamp is a thing by itself: Shift+A, "lamp", hangs 3 m over what is under the mouse and lights it at once. Its angles, candela, warmth or colour are in the panel, for several too, and a ball on the edge of its cone opens it. Or it belongs to a model, so that all posts shine. The sun: hour, day, latitude. Materials of a model: colour, roughness, metal, emission.
5. Ctrl+S, which asks a new scene for its name. A game reads the file in one line. **One start is for many files**: the menu File has New, Open, Open recent, Save as and Collect into a folder, and a scene thrown onto the window is opened. What is not saved is asked about first.
6. **Who knows no key** has all of it in the menus along the top: File, Edit, View, Select, Add, Object, Sky, Help, as in Blender where it has them. One table of commands makes the menus, F3, the page of keys and the keys. A state has a tick, a choice of one has its lines within, what cannot be done is grey and says why. A motion begun there goes as if the mouse were beside the thing. Sky has the hour, the day and the latitude, dragged.

Checked against the manual and the key map of Blender 5.3; all rows are built.

| Keys, as in Blender | |
|---|---|
| middle button; with Shift; the wheel, or with Ctrl | the camera goes round, aside, nearer |
| numpad 1, 3, 7, with Ctrl from the other side; 9; a click on the axes at the top right | front, right, top; the opposite side. The axes, the lens and the hand under them are dragged too |
| numpad 2, 4, 6, 8, with Ctrl; + and - | round by 15°, aside; nearer and farther |
| numpad `.`; Home; 5 | to what is chosen; to all; without perspective, as a view along an axis is until it is turned |
| Shift+\` | flight by W A S D, E and Q, Shift faster, the wheel changes the speed; a click or Enter stays, Esc or the right button returns |
| click, with Shift; B or a drag; A, Alt+A | choose, one more; by a rectangle; all, none. A second click takes what is behind |
| **G, R, S** | move, turn, scale with the mouse, no button held. Then X, Y, Z: along an axis, twice: of the thing, thrice: none; Shift+Z: all but it; digits, `.`, `-`, Backspace: so much; S with a letter stretches shapes, other things have one size; Ctrl: by steps of 1 m, 5°, 0.1, with Shift 0.1 m, 1°, 0.01; Shift: finely. A click, Enter or Space keeps, the right button or Esc gives back |
| Alt+G, Alt+R, Alt+S | to the middle of the world, unturned, size 1 |
| Shift+D, or Alt+D; Delete, or X, which asks first | a copy that is moved at once, a linked one of Blender by either key: the model is shared, with its materials and its own lamps; the place, the size and colour of a shape and the numbers of a lamp by itself are of each; away |
| H, Alt+H, Shift+H; / | hide, show all, hide the others; the chosen alone. For the eye: the file has nothing of it, a game shows all |
| M; Shift+G | into a group, which is a collection there; all of its group are chosen |
| `,`; Shift+Space | whose axes the arrows have, of the world or of the thing; which handles there are, at first the arrows: menus there |
| Z; Shift+Alt+Z | how it is drawn: lit, or a `SceneView`: triangles, normals, versions, overdraw; the grid of the floor, there all that is over the picture |
| N, F2, F3 | the panel of numbers; a name; search for a command |
| Ctrl+Z, Ctrl+Shift+Z; Ctrl+S, Ctrl+Shift+S | back, again; save, by another name |
| Ctrl+N, Ctrl+O, Ctrl+Shift+O | a new scene; a file; one of the recent files, scenes and models |

- **A laptop**, as two settings of Blender: Alt with the left button is the middle one, digits are the numpad, `.` too, which there is another menu.
- **Other than there**: a rectangle takes also what is behind other things; a stretched shape is never askew, a turned one takes its share; the camera stops straight above; the pointer stops at the edge of the window, where Blender takes it round. **Without perspective** the sky is one colour, and planes under 1 mm apart are one in a picture 100 m high. **Not there yet**: the middle button that picks an axis during G; R twice, a turn by a ball.
- Ours, for Blender has none, or another: files thrown onto the window are things at once, there a dialog of import comes first; a ball on each side of a chosen shape pulls that side, with Ctrl to whole metres, and the opposite one stays; Ctrl while a new shape hangs puts its sides on whole metres, not its middle, so 1 m and 2 m meet; End drops to what is below, or lifts out of it; F1, F11 and F12 as in every program of the engine, F12 a picture there too; the graph of the frame, F2 there, is F4. **L locks**, Alt+L unlocks all: a flat box of 20 m and more is ground and locked from the start; there L makes a thing local. `[` and `]` turn the sun by an hour; for a model Shift with the right button does, as there. **Not here**: Tab, the inside of a mesh, is Blender's.
- **Up is y, in the file, the panel and the code**, so G Y lifts, where Blender has G Z; an export of glTF turns the axes by itself.
- **An agent** does the same beside them, once the menu Edit or `--remote` opens it a door: section 5.

## 2. What becomes a brick

| | The brick | Where |
|---|---|---|
| what stands where, a value and its text | `Layout`, `EditHistory`: `scenefile/README.md` | a module `prostor-scenefile`, on `model` and jsoniter |
| it stands in a scene | `app.stand`: `StandingLayout` | `engine` |
| what is under the mouse | `app.pick`: `ScenePick` | `scene`, `engine` |
| moving by the mouse and by G, R, S; going round | `PlaceHandles`, `OrbitCamera` | `engine`, beside `FlyingCamera` |
| metres on the floor | `app.floorGrid` | `engine` |
| what is chosen is seen | a box by `app.lines` | `engine` |
| questions from outside | `RemoteServer`, by `explain`, `counts`, `report`, `savePng` of the app | `prostor-remote`, on `engine` |

**In `editor` stay** keys, panels, selection, locks, steps, when a file is saved and what is asked before closing (decision 25a).

### Picking
```scala
val hits = app.pick(app.input.x, app.input.y, without = locked)   // from front to back, then what is within 4 pixels; empty: the sky
val behind = app.pick(app.input.x, app.input.y, without = ArraySeq(dragged))   // hit.node, part, stand, place in the world, pixels from the mouse
```
`scene/DESIGN.md`, 8. A question, as `explain` is: a list of its own selects and culls by the passes of a frame, but for 9×9 pixels around the mouse, draws the numbers of objects and reads them back. A frame without a question pays nothing.

| | cut-outs | bent, or moved by GLSL | a post of 0.3 pixels | every card | price |
|---|---|---|---|---|---|
| **9×9 numbers on demand** | exact | exact | found from 0.2 pixels on | yes | **0.45 to 0.75 ms** till the answer with four layers, 0.8 to 1.7 while others use the card |
| the picture of `SceneViews` | exact | exact | lost: samples are averaged | yes | a pass over the whole picture |
| rays on the CPU | holes are hit | wrong | missed | yes | meshes kept in the heap or read again (`docs/worlds.md`, 5) |
| ray queries | need candidates | live meshes only | missed | no | `hasRays`, radius, memory |

- **From `SceneViews`** come the vertices, and the way through the lists. Its picture is unfit: `Rgba16Float` counts exactly up to 2048, and glass that hides less than half is not in it. A pixel is 5×5 texels of one sample, each a place and a number of 28 bits.
- **What is behind**: up to four layers in one list, each without the objects of those before. An object is a part of a node, and four of them may be of one car: `without` leaves out whole things. It serves the second click, a drag that must not hit itself, what is locked; the drop is `scene.pick` by a camera that looks down.
- Not found: smoke, `Lines`, passes of the program. The editor finds a lamp by its mark, a disk of its colour, as large from afar; Shift+Alt+Z hides the marks with the grid, and then no click takes them.
- `app.beginPick`, whose `ready` never waits, is for a game that lights up what is aimed at.

### Handles
```scala
if (handles.follow(place, viewpoint, app.input)) app.scene.move(node, handles.place)   // while held
if (handles.isDone) put(handles.place)                    // let go: one step of undo
```
How they are made: `engine/README.md`, 2, and `engine/DESIGN.md`, 4. Several things: the handles follow their middle, `PlaceHandles.middle`, and each goes to `handles.carried(where it stood)`.
**Not ImGuizmo**, though our imgui-java has it: float matrices, only with panels, deaf to the scripts of `HeadlessRun`, and an assertion of ImGui ends the process.

## 3. The file of a scene

A **layout**, for `Scene` is what is on the card. JSON, a line a thing:
```json
{"layout":1}
{"sky":{"latitude":0.97,"day":172,"hour":17}}
{"model":"post","file":"props/post.glb","lamps":[{"node":"lantern","candela":4000,"kelvin":2700,"outer":1.3}]}
{"model":"red car","file":"props/car.glb","materials":{"paint":{"color":[0.6,0.02,0.02]}}}
{"thing":"block-3x8d","box":[12,2.4,0.3],"grid":true,"at":[0,0,9]}
{"thing":"lamp-3k7d","lamp":{"candela":800,"kelvin":2700,"inner":0.5236,"outer":0.7854},"at":[2,3,0],"pitch":-1.5708}
{"thing":"post-k3f9","model":"post","at":[12.5,0,-3],"yaw":1.5708,"group":"yard/lights"}
{"thing":"slab","box":[40,0.2,40],"material":{"color":[0.3,0.3,0.28],"roughness":0.9},"at":[0,-0.2,0]}
{"thing":"start-2x7q","at":[0,0,18],"own":{"kind":"start"}}
```
- **Git merges it as it is**: no commas between lines, no counts, no numbers that shift. Lines are sorted by name, and a new name ends in four random letters, so two people seldom meet; changes in lines side by side are a conflict all the same, to be ended by keeping both. A double is refused with its line, and so is a thing whose model has none: git merges both in silence. Unity needs [a tool of its own](https://docs.unity3d.com/Manual/SmartMerge.html) to merge scenes.
- **An untouched line never changes**: metres are rounded to 0.1 mm, radians to 1e-5, when a thing is put and not when it is written; what a drag has not changed keeps its number. A box stands on its place, in the middle of it, as what is put on the ground does.
- **A model is a name for a file and for what is changed in it.** A file that moves is one line; cars of two colours are two models. `file` is relative to the layout, and Save as into another folder names it anew from there: `../yard/props/car.glb`. Nothing is copied. **Collect into a folder** copies: the scene as it is seen, saved or not, with all files of its models, into a folder that can be given away, `scenefile/README.md`, 5. What is open stays what it was, its file too: the folder is a copy and no place to work.
- **A shape and its size are in the line of the thing**, a copy is stretched for itself: `scenefile/DESIGN.md`. `grid` is lines a metre apart, which a new shape has; its colour is a factor on them.
- **A lamp in the line of a thing** is written as one of a model, without a node: along +z of the thing, `inner` and `outer` radians from there, `kelvin` or a `color`, never both. It has no `scale`. A game has it by `yard.lamp(name)`.
- **Places are in the world, a group is a label.** To move it changes all its lines. Rejected: parents, by which one line moves a yard: a merge that loses one moves its children, a cut into parts must follow the tree.
- **`own` is the game's**, any JSON, kept and given back. A thing without a model is a place: a start, a trigger.
- **A model that is gone or unreadable**: its lines are kept. For a game `nextFrame` throws it, as ever (decision 25a); the editor takes it by `onFailure`, leaves the magenta boxes and lists the name. **One that changed**: a node or material that is no more is told and its line kept. `yard.readChanged()` reads a model again whose files were written; it is asked four times a second, not when the window gets the focus: an export may last longer than the way back to it.
- **Versions**: the first line. An older file is read and saved as the newest. A newer one, an unknown field and a mark of a merge are refused with the line: in silence the next save would lose them.

**A game**:
```scala
val yard = app.stand(Layout.read(Path.of("yard.jsonl")))  // returns at once, as `app.load`
val post = yard.node("post-k3f9")                         // to be moved, or given a sound
yard.show(next)                                           // another layout: only what differs changes
```
Each thing is a node with its model under it: 100 000 are read in 0.2 s, stand up in 0.3, 1.8 KB each with their lines, and one moved is shown in 1 to 6 ms (`engine/DESIGN.md`, 10). Forests are not for this file. Physics and sound read the file without Vulkan.

**A large world** has no layout: the program gives its `WorldPart`s to `WorldStreamer`, `loading/README.md`, "A world larger than the memory".

**KrightGameTools gives** `Pga3dEdge` for handles, `Pga3dAABB`, `FlatArray`; no JSON, no undo. No format of a game: a converter from one is its user's.

## 4. Undo and the stages of a frame

**Undo is a list of values.** A `Layout` is immutable, steps share what did not change, and nothing has to know how to undo itself:
```scala
history.put(layout.moved("post-k3f9", place), "move post")   // a drag is one step
yard.show(history.undo())
```
`show` compares by reference, then by value, for a file that is read anew shares nothing: undo, an agent and a merge by git go one way. Rejected: commands, a class with an undo for each kind of change.

**The pipeline stage by stage** is F2, the graph of the frame with the picture of each pass, and the views of `ScenePanel`.

## 5. `prostor-remote`

```scala
val remote = app.scope(new RemoteServer(app))   // the editor does it by a tick in a menu, or `--remote`
remote.add(RemoteTool("change", "…", parameters)(answer))    // a tool of the program
while (app.nextFrame()) { …; app.draw(viewpoint); remote.answer() }   // a piece of one question a turn, after the draw: panels are in the picture then
```
| Tool | Gives |
|---|---|
| `nodes`, `explain`, `counts` | what stands, why it is not seen, what is dear |
| `picture`, `pixel`, `pick` | a png of the window or from any place, in any `SceneView`; cd/m² and a place; the thing |
| `image`, `frame`, `settings` | any image of the frame; times and the graph as text; the lines of `AppSettings.text`, read or changed |
| of the editor: `layout`, `change`, `undo`, `select`, `save`, `collect` | **an agent writes the lines of the file**: one form to learn, and each change is a step of the same undo, named "agent: …" in the line at the bottom |

- **The program speaks MCP itself**, without an adapter between: one address takes a POST and answers with one JSON object; the JDK's `jdk.httpserver` is enough. The revision [2026-07-28](https://modelcontextprotocol.io/specification/2026-07-28/basic/transports/streamable-http) has no sessions; older clients, which begin with `initialize`, are answered too.
- **Closed by default**: no server until a program makes one; the editor opens and closes it while it runs, shows a green sign while it is open, and does not remember it for the next start. It binds the loopback address, and no argument gives another. A foreign `Origin` or `Host` gets 403, so no web page reaches it. Any program of this machine may ask, without a password. The port is always the same, so a client is told once.
- **A person and an agent at once**: a change waits while something is dragged or typed or a menu is open, 15 s at most, then the agent is told that nothing was done. A line that the person has changed since the agent read it is not written over: it is told the new one. A step of the person is undone only by its name. If they have opened another scene since, nothing is changed until the agent has looked at it.
- No tool runs code or takes a path; `save` writes the open file alone, none for a new scene, whose name is the person's to give; `collect` makes a new folder beside that of the scene and goes over nothing; a model is of a file that Shift+A offers. A picture asked after a change has it. How to use it: `remote/README.md`, `examples/editor/README.md`, 4.

## 6. Not built

- **More panes**, each with its camera; a second picture by hand: `light/README.md`, 3. An outline of what is chosen. Parts of a large world out of a layout. Layouts within layouts.
- Brushes for hills, roads and scattered forests: another kind of data. The inside of a mesh and textures are Blender's; animation, triggers and scripts the game's, in `own`.
- Not measured: anything on the Steam Deck.

## 7. Decided

1. The file is lines of JSON, places in the world, groups as labels, no parents.
2. An agent may change and save while its door is open: each change is a step of undo.
3. A yard of models, slabs and shapes on flat ground is enough for the first scene; hills are a stage of their own.
4. Keys and habits are those of Blender; it is for looking at models in the engine and trying them in a scene, no replacement of it. The letters are the axes of the engine: G Y lifts, for up is y.
5. The door for agents has no password: a program runs on the machine of its owner, and it is no payment system.
6. Formats of a program's own open in it as glTF does: the program gives its readers in a `main` of its own, and the editor names none of them.
