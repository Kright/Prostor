# prostor-scene

A retained scene: models stay on the GPU, changes alone travel, the GPU culls and draws. It is `app.scene`.

## 1. What a program writes
```scala
val scene = app.scene
val car = app.load(Path.of("car.glb"))
val forest = app.load(Path.of("tree.glb"), trees)  // many places, one model
scene.lod(forest.root, NodeLod(detail = 0.5))  // coarser versions, sooner
while (app.nextFrame()) {
  scene.move(car.root, state.pose)
  scene.move(forest.root, 7, felled)  // one tree of them
  if (car.isLoaded) {
    scene.emit(car.root, if (state.isBraking) 1 else 0, car.model.nn.material("brake"))  // this car alone
    scene.change(car.model.nn.material("paint"), blue)  // all of the model
  }
  app.draw(app.look(state.head))
}
```
```scala signatures
scene.move(node, pose); scene.move(root, stand, pose)  // as in the model: relative to the node above
scene.add(model, places): SceneNode           // `car.model.nn`, or what `scene.load(model)` gave; one place or a motor too
scene.add(model, place, under)                // on another node: it moves, hides and goes with it
scene.add(place, name = "node", under = null): SceneNode  // without a model
scene.remove(node)                            // with all below it
scene.show(node, isShown = true)
scene.seenIn(node, kinds)                     // in these alone: ViewKind.Mirror, Shadow for the head of the driver
scene.emit(node, factor, material = null)     // times what its material emits, of all of them without a name
scene.change(material, to)                    // `paint.value.copy(roughness = 0.1)`; glass out of metal too
scene.lod(node, own); scene.fixVersion(node, version)  // section 2; null: as before
scene.roots; scene.node(path): SceneNode; node.node(path)  // by the end of its path, "car/wheel_fl"; below a node
node.inWorld(stand = 0): Placement            // `writeInWorld` for each frame: it makes no object
node.box(stand = 0): Pga3dAABB | Null          // around all that it draws, in the world
```
- **Many of a kind are one `add` with places**: 100 000 in 0.8 ms, as many `add`s 10 to 12, 0.4 KB of heap each.
- **Only what moves is paid for on the CPU**: 100 000 a frame 5 to 20 ms (Ryzen 5950X).
- `show` and `seenIn` hold for all below; of `lod` and `fixVersion` the nearest above holds.
- **Threads**: `load` from any; all that changes the scene from one, the loop. `load` makes the shaders of its materials; the first `change` into glass or another state may wait for its own: `compiling`, `engine/README.md`, 3.
- **Trap: equal materials of one model are one**, those of two models never. To paint one car of two, load it twice; equal images are there once.
- A `SceneModel` is closed by who loaded it, with its nodes. `notes`: what is drawn otherwise.

## 2. Versions and distances
The import makes coarser versions; a frame shows the last with an error under `lodPixels` of `app.settings`, 1 at first, on all displays, in shadows and mirrors.
```scala signatures
NodeLod(detail = 1, begin = 0, end = Double.PositiveInfinity, band = 0.1, distances = ArraySeq.empty, childrenAreVersions = false)
```
- **`detail`**: with 2 each version stays up to twice the distance. The car of the player 4, a wood 0.5.
- **`begin`, `end`**, metres to the ball around the thing: nearer and farther nothing is drawn, no shadow either; it comes and goes over the tenth before each, `band`. For grass.
  Trap: a map of the sun lacks its shadow until drawn anew: end it where no shadow is seen.
- **`distances`**, up to four: from each on the next version, whatever the errors, for `Mesh.ofVersions`. To the ball too: cut a long runway.
- **`childrenAreVersions`**: the `distances` are of the nodes below, the finest first, each with meshes and materials of its own:
```scala
val house = scene.add(place, name = "house")
scene.add(near, Placement.id, under = house)
scene.add(far, Placement.id, under = house)
val r = scene.ballOf(house).nn.r
scene.lod(house, NodeLod(distances = ArraySeq(Math.max(150 * factor - r, 1)), childrenAreVersions = true))
```
  All share one ball, so one is always there; two nodes by `end` and `begin` can leave a hole. A far one hidden from shadows has none.
- **Those of a file** are mostly to the centre: take off `r`, after the `factor` of the player, down to 0 for `begin` and 1 for `end`. If near and far overlap or gape, take the larger.
- **Softly or at once**: `lodBand` of the settings, 0.01 at first, 0: at once. Four frames to pass it are enough: 1 % at a walk, 5 % at 30 m/s, 0.3 ms of the Deck. With one sample a pixel all switch at once.

**What is behind other things is not drawn**, `skipsCovered` of the settings, on in an app: the same picture. It takes 0.2 ms at 7680×1440 or on the Deck, saves 0.15 to 0.4 ms a million triangles, `app.counts.displays(0).coveredTriangles`.
`hasMeshlets = true` does so with parts of meshes: `docs/meshlets.md`.

## 3. Materials
`Material`: `model/README.md`.
- **A window is one sheet, `doubleSided`, with its front outwards**: its back mirrors no sky, or it gets a grey veil. Objects are sorted whole: a pane is its own mesh.
  Over 1280×800: 19 µs on the RTX 4080, Deck 480. **Coloured by `baseColor` or a map**, not by your GLSL alone.
- **Markings** of a road, tracks, patches: `MaterialState.Marking(layer)`, a mesh in the ground or just above, a higher over a lower. With vertices where the ground bends; cut a long one.
  Over 1280×800: 23 µs and 1.0 ms.

**One of your own** begins from the standard one and never computes light:
```scala
final case class Wet(level: Float, puddles: GpuTexture) derives GpuStruct

val wetRoad = MaterialType("wet_road", """
  Surface surface(SurfacePoint at, MaterialRow row, Wet own) {
    Surface s = standardSurface(at, row);  // all that the `Material` says
    s.roughness = mix(s.roughness, 0.05, own.level * sampled(own.puddles, at.uv).r);
    return s;
  }""") { (slot, maps) => Wet(slot.numbers("wetness").toFloat, maps("puddles")) }
```
`types = ArraySeq(wetRoad)` of `ProstorApp` or `Scene` takes it; a material has `slot = MaterialSlot("wet_road", numbers, maps)`. Two: the example `islands`.
```scala signatures
MaterialType(name, surface, movement = null, uses = ArraySeq.empty, isTraced = false, surfaceUses = ArraySeq.empty, parameters)   // surfaceUses: pieces with `dFdx`, which no vertex has
VertexMovement(glsl, reach, movesShadow = true, givesHeight = false)  // `vec3 moved(VertexPoint at, Wet own)`, by `reach` metres; `inout`: colour too. givesHeight: hills of a flat mesh
model.parameters(name, materialType): SceneParameters[P]  // `scene.change(road, Wet(level, puddles))`: 8 bytes, every frame if need be
```
```glsl
struct SurfacePoint { vec3 place; vec3 normal; vec4 tangent; vec2 uv; vec4 color; vec3 toEye; ivec3 origin; bool front; };  // metres from `origin`
struct Surface { vec3 color; float alpha; vec3 normal; float metallic; vec3 emission; float roughness; float occlusion; float transmission;
                 float diffuseRoughness; float specular; float diffuseTransmission; vec3 diffuseTransmissionColor; bool polished; vec3 reflectsFrom;  // these two: mirrors
                 vec3 evenNormal; };
struct VertexPoint { vec3 place; vec3 normal; vec2 uv; vec4 color; ivec3 origin; int object; };
vec2 worldUv(SurfacePoint at, float metres);  // a texture tiled in x and z; metres: whole, or 1 / whole
```
- **`sampled(own.map, uv)`** reads a map as its `Texture` says, never `textures[map]`.
- **`s.alpha` is that of `baseColorMap`, of `Opaque` ones too**, as a mask of paint; colours far away are weighted by it. Else use a map of its own, `MapRole.Data`.
- **Black specks by a lamp that shines along a surface** are relief of `s.normal` that leans away from it. Give `s.evenNormal`, the normal without that relief, and it is seen the less the lower the lamp. A `Material` with a normal map has none.
- **What sways is drawn into the maps of shadows in each frame**, unless `movesShadow = false`.
- **A live picture**, of a rear camera, is a `GpuTexture` in such parameters, with `1 / scale` beside it for cd/m².
- A slot without its type is drawn as the standard one; `notes` says so.

## 4. Mirrors
A mirror is a material; the front of its mesh reflects the world:
```scala
val car = app.build("car")(GltfReader.read(Path.of("car.glb")).withMaterials(m => if (m.name == "mirror") MirrorMaterial(m) else m))
app.scene.mirrors.longestSide = 1024
app.scene.mirrors.fade = MirrorFade(gone = 16, whole = 32)
if (car.isLoaded) app.scene.mirrors.turn(car.node("mirror_left").nn, adjusted)  // in a frame
```
```scala signatures
MirrorMaterial(material)  // bent as the normals of the mesh say
MirrorMaterial(material, radius)  // as a ball of so many metres; MirrorMaterial.flat
MirrorMaterial(material, radiusAcross, radiusUp)
scene.mirrors.turn(node, turn, clearance = 0.03)  // null: as the mesh
scene.mirrors.scale = 1.25  // its pixels for one of the display
scene.mirrors.longestSide = Int.MaxValue  // pixels of a picture at most
scene.mirrors.fade = MirrorFade.none
scene.mirrors.isOn = true  // false: the sky in every glass
scene.mirrors.choice: MirrorChoice  // with rays, which glass has a picture: MirrorsByPixels(), MirrorsByCamera, MirrorsByRays
```
- **`turn`**: the mesh stays and shows what it would turned about its middle by a `Pga3dRotor` of its node, but for `clearance` metres before it: more than its rim is high, or a gap shows. `Pga3dRotor.id` for that alone.
  Aim: `Pga3dRotor.rotation(normal, (toEye + toRoad).normalizedByNorm)`, all unit.
- **The glass is a metal**: `baseColor` is its tint, `metallic` how clean it is. A hollow one is refused. Lines and your passes are not there. A convex one puts near things aside; not by rays.
- **Price** of three mirrors, ms: 0.4 of the RTX 4080 at 7680×1440; two on the Deck 0.7 to 1.1, 0.3 to 0.7 with `scale` 0.5.
- **Water, a wet floor**: `scene.mirrors.level.height = 0.0` draws the world upside down for each display, `NaN` ends it; `levelMirrored` of `LevelMirror.glsl` shows it in your material. `prostor-nature` has a sea.
- **Small ones, of other cars, without rays**: `fade`, pixels of the longer side on a display. From `whole` down a picture gives way to the sky, from `gone` down is none: nine cars 0.65 ms for 1.04.

## 5. What moves
**Vertices of this frame**, a flag:
```scala
val flag = scope(scene.live(cloth, red, pole))  // a copy; `flag.node` moves as any other

for (i <- FastRange(flag.positions.size)) {
  val height = waveAt(flag.positions.x(i), seconds)
  flag.positions.set(i, flag.positions.x(i), flag.positions.y(i), height.metres)
  flag.surface.setNormal(i, height.slope, 0, -1)
}
scene.update(flag)  // bounds are found, normals yours
```
Make its mesh with `Mesh(…)`: the import reorders vertices. Half a million: 4.2 ms of CPU, 0.3 of the Deck.

**A mesh bent by bones**, an arm, a spring; up to four a vertex, and the program says where they are:
```scala
val spring = SolidMesh.cylinder("spring", radius = 0.05, length = 1).onBones(0, 1)(point => point.x + 0.5)  // the share of bone 1
val loaded = scene.load(Model(spring, steel))  // or `app.build`, and `bend` of what it gives
val node = scene.add(loaded, place)

val bones = FlatArray.from(ArraySeq(Placement.id, Placement.id))  // yours, kept from frame to frame
bones(1) = Placement.at(0.2, 0, 0)  // 20 cm farther
scene.bend(loaded, bones)
```
- **A bone takes a vertex from where the mesh has it** to its place in the node: `Placement.id` leaves it. With bones at rest it is the place now times the inverse of that at rest. A skin of glTF is not read yet.
- **The pose is of the model**: things in different poses are loaded apart.
- **Traps**: two bones apart stretch what is between, a twist by θ thins it by cos(θ/2); a mirror or a lens is taken as at rest.
- **Price** of 8 things of 72 000 vertices and 150 bones: 0.04 ms of the RTX 4080, 0.12 more with rays, 0.56 of the Deck, 0.10 of CPU; 44 bytes a vertex.

## 6. What is under the mouse, why is it not seen, what is dear
```scala
val hits = app.pick(app.input.x, app.input.y)  // from front to back; empty: the sky
val behind = app.pick(app.input.x, app.input.y, without = hits.take(1).map(_.node.root))  // through all of the first
```
- **A `SceneHit`**: `node`, `part`, `stand`, `place` in the world, `pixels` from the mouse. Up to four in the pixel, or within 4.
- Not hit: holes of leaves, smoke, lines, your passes; glass and mirrors are.
- **It waits** for the last frame and 0.5 to 0.8 ms, first 0.1 s unless an `app.work` did `scene.preparePicks()`. `app.beginPick(x, y)` never: `ready` is null at first; close it.
- `scene.ballOf(node)`: a ball around all that is drawn at it and below it, hidden too; or null.

`docs/faults.md` first. `app.explain(car.root)` says why a thing is seen or not, `app.counts` what is drawn, `app.view = SceneView.Overdraw` paints a number instead of the light.
- **`explain`**, of all below the node too: who hides it, the material, the version and what chose it, on each display if it is seen, covered or how far aside, its shadow.
  What is black at night or under your passes is seen for it.
- **Without an app**: `scene.explain`, `scene.count`, `scene.views`, `scene.memory`; `DESIGN.md`, 8.

## 7. Memory
A buffer that grows costs a long frame, for a moment thrice its memory. A world that comes and goes gives `sceneLimits` to `ProstorApp`:
```scala
val limits = SceneLimits(geometryBytes = 500L << 20, imageBytes = 1300L << 20, objects = 100_000, materials = 5000)

def isWorthLoading(scene: Scene, rock: GeometrySize, imageBytes: Long): Boolean =
  scene.geometry.fillWith(rock) < 0.85 && scene.images.fits(imageBytes)
```
- **`SceneLimits.ofCard()`**: half of the free.
- **What does not fit is refused** by a `SceneLimitException` of `load` or `nextFrame`, the scene stays. Past `objects` and `materials` a frame takes 2 to 9 ms; before: `scene.reserve(n)`.
- Over 85 % some fit no hole. `vertexShare`: `scene.geometry.taken.vertexShare` of a world that stands.
- An object, a part of a node at a place, takes 100 bytes, and 64 more a display and frame in flight; `scene.objectsTaken`, `materialsTaken`.

## 8. Without `ProstorApp`, and what may be replaced
`new Scene(glsl, environment, formats, lods, room = limits)`, then `select`, `prepass`, `opaque`, `blended` in each list: `DESIGN.md`, 1. Which versions: a `LodRule`, a function of GLSL. Lamps and shadows: a `SceneLighting`, as `prostor-light`. What polished things mirror:
a `SceneReflections`, as `prostor-raytracing`, else the sky. Each shader by its name, `lit`, `brdf`, `surface`: `shaders` of `ProstorApp`, and `glsl/README.md`, "Shared GLSL".
