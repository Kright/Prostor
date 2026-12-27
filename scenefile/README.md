# prostor-scenefile

What stands where in a world: a **`Layout`**, an immutable value, and its file, a line of JSON a thing. A game shows it by `app.stand`, an editor changes it, git merges it.
Stands on `prostor-model` alone: physics, sound and tools read the file without Vulkan. How it is made and what it takes: `DESIGN.md`.

## 1. The file
```json
{"layout":1}
{"sky":{"latitude":0.97,"day":172,"hour":17}}
{"model":"post","file":"props/post.glb","lamps":[{"node":"lantern","candela":4000,"kelvin":2700,"outer":1.3}]}
{"model":"red car","file":"props/car.glb","materials":{"paint":{"color":[0.6,0.02,0.02]}}}
{"thing":"block-3x8d","box":[12,2.4,0.3],"grid":true,"at":[0,0,9]}
{"thing":"car-7m2q","model":"red car","at":[3,0,-4.25],"yaw":-0.6,"group":"yard"}
{"thing":"lamp-3k7d","lamp":{"candela":800,"kelvin":2700,"inner":0.5236,"outer":0.7854},"at":[2,3,0],"pitch":-1.5708}
{"thing":"slab","box":[40,0.2,40],"material":{"color":[0.3,0.3,0.28],"roughness":0.9},"at":[0,-0.2,0]}
{"thing":"start-2x7q","at":[0,0,18],"own":{"kind":"start"}}
```
Metres, y up, radians, linear colours, cd/m². The first line is the version; the others may come in any order and are written sorted by name.

| Line | Fields; those in brackets may be left out |
|---|---|
| `sky` | `latitude`, `day` of the year, `hour`: 12 is when the sun is highest |
| `model` | `file` of glTF or of a format that the app has a reader for, from the folder of the layout, with `/`; (`materials`): by name, what is another than in the file; (`lamps`) |
| `thing` | `at`: x, y, z in the world; (`model`), or a shape, or a (`lamp`); without any it is a place, a start or a trigger; (`yaw`), (`pitch`), (`bank`), (`scale`); (`group`): a label; (`own`): any JSON of the game |
| a shape, in the line of a thing | `box`, `ramp`, `cylinder`, `cone` or `ball`: width, height, depth; (`material`); (`grid`): `true` for lines a metre apart. It has no `scale` |
| a material | (`color`), a factor on a texture; (`roughness`), (`metallic`), (`emission`), cd/m² |
| a lamp, of a model or a thing by itself | `candela`; (`kelvin`), 6500, or a (`color`), of which the hue alone counts; (`outer`), radians from its axis to where its cone ends, π at most, all around without it; (`inner`), to where it begins to fall, 0; (`reach`), metres, else where 1 lx is left; of a model (`node`), whose +z it shines along |

- **A model is a name for a file and for what is changed in it**: cars of two colours are two models of one file.
- **A shape is for a scene in the rough**: walls, floors and steps are boxes; a ramp, whose high side is at its +z, is a road up or half a roof; ovals by unlike width and depth. Each stands on its place, in the middle of its bottom.
  Things of equal shapes share a mesh by themselves. **A `box` in the line of a `model`** is refused: write it in the line of each of its things, with their `scale` in its numbers; lamps that it had, as things.
- **A lamp by itself shines along +z of its thing**: `pitch` -1.5708 is down. It has no `scale`. One of a `model` is in each thing of it, for posts and cars.
- **No parents**: a thing stands in the world, and a group does not move it.
- **What is not understood is refused**, by a `LayoutException` with the line, its number and what to do: an unknown field, a name twice, a thing whose model has no line, a newer version, the marks of a merge.

## 2. The value
```scala
val yard = Layout.read(Path.of("yard.jsonl"))
val post = LayoutThing(yard.newName("post"), "post", Placement.at(12.5, 0, -3, yaw = 0.5))
val next = yard.withThing(post).moved("slab", Placement.at(0, -0.1, 0))
val starts = next.things.values.filter(_.own != null).map(_.place)
next.write(Path.of("yard.jsonl"))
```
```scala signatures
Layout.read(file): Layout; Layout.parse(text, folder = Path.of(""), name = "layout"): Layout; Layout.empty(folder): Layout
layout.withThing(thing); layout.withModel(model); layout.withSky(sky)   // new, or in place of the one of this name
layout.withLines(text)                          // lines of the file, all of them or a `LayoutException`: what an agent or a hand has written
layout.withoutThing(name); layout.withoutModel(name)                    // a model that things are of is not taken away
layout.moved(name, place)                      // rounded: 0.1 mm, 1e-5 radians, six digits of the scale
layout.thing(name): LayoutThing; layout.model(name): LayoutModel; layout.fileOf(model): Path
LayoutThing(name, shape: LayoutShape, place)   // LayoutShape(kind: SolidShape, size, material = LayoutMaterial.none, hasGrid = false)
LayoutThing(name, lamp: LayoutLamp, place)     // LayoutLamp(node = null, candela, kelvin = null, inner = 0, outer = null, reach = null, color = null)
layout.newName(kind, random = Random)          // "post-k3f9", with a digit always
layout.newNameLike(name)                       // for a copy: of "post-k3f9" it is "post-…", of "wall-left" "wall-left-…"
layout.text: String; layout.write(file)        // all of the file or nothing
layout.wayTo(file): String                     // the `file` of a model, "../props/car.glb"
layout.inFolder(folder): Layout                // the same for a file there: each model's file is named anew, nothing is copied
thing.place: Placement; thing.own              // the JSON of the game, as it was written
thing.isPlace; thing.shape                      // `shape.kind.mesh("wall", shape.size)` for physics
CollectedLayout.of(layout)(filesOf)            // section 5
new EditHistory(start)                         // put(next, "move post"), undo(), redo(): each gives a `Layout`; inFolder(folder): all steps
```
- **A shape that is `moved` with a scale becomes larger by it**, in metres, and has no scale after.
- **A line that is not changed stays to the letter**, its spaces and the order of its fields too. Empty lines are dropped, and there are no comments.
- **To keep many values is cheap**: they share all that is the same. `next.thing("slab") eq yard.thing("slab")` says that nothing has changed.
- **Into another folder** goes `layout.inFolder(folder).write(folder.resolve("yard.jsonl"))`: by `write` alone the models would be looked for beside the new file.
- `own` is a `JsonText`: its `text` is for the reader of JSON that the game has.

## 3. In a scene
By `prostor-engine`:
```scala
val yard = app.stand(Layout.read(Path.of("yard.jsonl")))           // returns at once; its models come as those of `load`
val post = yard.node("post-k3f9")                                  // to be moved, or given a sound
yard.show(next)                                                    // another layout: only what differs changes
```
```scala signatures
yard.show(next)
yard.node(thing): SceneNode                    // one and the same from the first moment; a magenta box is under it until the model is there
yard.lamp(thing): PlacedLamp | Null            // of one that is a lamp by itself: `factor = 0` puts it out
yard.model(name): SceneModel | Null            // null until it is read
yard.readChanged()                             // models whose files were written since are read again
yard.failure(name): ModelException | Null      // why the last reading of a model gave nothing
yard.onFailure(take): this.type                // take(model, why); else the next `nextFrame` throws a `ModelException`
yard.layout; yard.close()
```
- **What the program has moved stays where it is** until its line has another place.
- **The sky** of the file is shown by `environment = new EarthSky(heavens)`; one with a clock goes on by its clock.
- **Read the file anew when it changes**, as `yard` of `examples/README.md` does: what is equal in both is not touched, and no model is loaded twice.
- **A model exported once more is seen at once** by `yard.readChanged()` in the loop, or some times a second. What stands stays until the new one is there, and if that is cut short or broken:
  it is told as any failure and read again when its file, or one beside it, changes. Materials and lamps of the layout hold for the new one; a `SceneModel` that the program has kept is closed.
- For forests there are the `places` of `app.load`: here each thing is a node, 1.8 KB with its line, and `show` walks over all, 1 to 6 ms for 100 000.
- **Two models of one file** share its images, not its meshes.

## 4. In git
Changes of different things merge by themselves, for no line knows of another. By hand:
- **Two changes in lines side by side** are a conflict of git, though both are right: keep both. Of new lines a name that ends in four random letters, as `newName` gives, makes it seldom.
- **A thing moved by both**: keep one of the lines. Until the marks are gone the file is refused with the number of theirs.
- **A thing twice, or a model that one has deleted and the other uses**: git says nothing, the file is refused with the line.

## 5. A folder that can be given away
The scene with all files it needs, for somebody else or for the repository of a game. A build may do it, the editor does it by "Collect into a folder…":
```scala
val yard = CollectedLayout.of(Layout.read(Path.of("yard.jsonl")))(GltfReader.filesOf)   // of `prostor-gltf`
println(s"${yard.files.size} files, ${yard.bytes / 1000000} MB")
yard.write(Path.of("given/yard/yard.jsonl"))
```
```scala signatures
CollectedLayout.of(layout)(filesOf: Path => ArraySeq[Path]): CollectedLayout   // a file that is not there is an `IOException` with its name
collected.files: ArraySeq[CollectedFile]       // file.from, file.way, file.bytes
collected.bytes                                // of all of them
collected.taken(scene): ArraySeq[String]       // ways, the scene's too, where a file is already: `write` goes over it
collected.write(scene, tell = _ => ())         // the scene file in the other folder; tell(bytes) hears how many are copied
```
```
given/yard/yard.jsonl                  "file":"props/car.glb"       as before: it lay below the folder of the scene
given/yard/props/car.glb
given/yard/models/kenney/house.gltf    "file":"models/kenney/house.gltf", was "../../assets/kenney/house.gltf"
given/yard/models/kenney/textures/wood 1.png
```
- **What lay in the folder of the scene or below it has the same way there**, and its line stays to the letter. What lay elsewhere goes into `models`, by the name of its folder; a second `kenney` is `kenney-2`. Two folders of which one is in the other stay so.
- **A model has beside it what it had**, so its own URIs hold. A file that many name is copied once.
- **All or nothing**: it is copied into a folder `.yard.jsonl.….part` there, then each file is moved to its place, the scene last. An error, a `tell` that throws or an interrupt of the thread takes away what this run has made, and nothing else; only of an older copy the files that were moved over before a move failed are lost.
- **Never over a file that the scene is made of**: that is refused, and so is a folder in the place of a file.
- **Every line `model` counts**, one without things too. Files that `own` of a thing names are the game's: they are not known here.
