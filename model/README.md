# prostor-model

Models as plain data: meshes, materials, images, trees of nodes; and shapes, grounds and images that a program makes itself. No Vulkan, no sound: a scene draws it, physics and sound read it. How it is made and
why: `DESIGN.md`, for who changes this module or writes a reader of files.

## Example

```scala
Using.resource(Arena.ofShared()) { memory =>
  given Arena = memory
  val corners = Array(Pga3dPoint(-5, 0, -5), Pga3dPoint(-5, 0, 5), Pga3dPoint(5, 0, 5), Pga3dPoint(5, 0, -5))
  val uvs = Array(Uv(0, 0), Uv(0, 1), Uv(1, 1), Uv(1, 0))
  val floor = Mesh("floor", FlatArray.from(corners), triangles = Array(0, 1, 2, 0, 2, 3), uvs = FlatArray.from(uvs))
  val model = Model(floor, Material("wood", baseColor = LinearColor(0.4, 0.25, 0.1), roughness = 0.6))
  val triangles = model.root.parts(0).mesh.triangles(lod = 0)
}
```

The suite `ReadmeSuite` compiles and runs what is here. Without `normals` they are the mean of the triangles around a vertex, by their areas: corners that are not shared stay sharp. LODs and textures need an
import: `app.build("floor")(model)` of an app does it.

## Shapes
**Shapes without a file** are `SolidMesh`. A program makes a model of them:

```scala
def lantern(using Arena): Model = {
  val iron = Material("iron", baseColor = LinearColor(0.03, 0.035, 0.035), metallic = 0.6)
  val glow = Material("glow", emission = LinearColor(1, 1, 1))
  val lamp = Node("lamp", Placement.at(0, 3.9, 0), parts = ArraySeq(MeshPart(SolidMesh.sphere("bulb", radius = 0.15), glow)))
  Model(Node("lantern", children = ArraySeq(lamp), parts = ArraySeq(
    MeshPart(SolidMesh.box("foot", -0.2, 0, -0.2, 0.2, 0.3, 0.2), iron),
    MeshPart(SolidMesh.cone("post", radius = 0.07, toRadius = 0.04, y = 0.3, toY = 3.75), iron),
    MeshPart(SolidMesh.cone("hat", radius = 0.3, toRadius = 0, y = 4.05, toY = 4.25), iron))))
}
```

```scala signatures
SolidMesh.box(name, x, y, z, toX, toY, toZ); SolidMesh.box(name, box: Pga3dAABB)
SolidMesh.cylinder(name, radius, length, sides = 32)           // around x, as a wheel
SolidMesh.cone(name, radius, toRadius, y, toY, sides = 32)     // around y, as a post
SolidMesh.sphere(name, radius, rings = 16)
SolidMesh.bar(name, from, to, thickness)                       // from a point to a point
SolidMesh.faces(name, outlines)                                // flat convex faces that enclose something
SolidMesh.pane(name, corners)                                  // glass, or a mirror
SolidMesh.alongX(name, halfWidth)(outline)                     // the body of a car, by its side
SolidMesh.between(name, from, to, isSmooth = false)            // two outlines
SolidMesh.loft(name, outlines, isRing = false)                 // a smooth skin over many: a hull, a wing, a torus; a point or an outline given twice is a sharp edge
Mesh(name, positions, triangles, uvs = null, normals = null)
mesh.colored(color)                                            // of each vertex, by its place and normal; multiplies the colour of the material
mesh.transformed(affine)                                       // 4 × 4, may mirror and shear
mesh.onBones(from, to)(share); mesh.onBone(bone)               // bent by a program each frame: `scene.bend`; last of all, for bones take it from where it lies
Mesh.joined(name, meshes: Mesh*)                               // several drawn as one: parts of a machine, each on its bone
Mesh.ofVersions(name, versions: (Mesh, Double)*)               // versions made by hand, the finest first, each with its error in metres
mesh.triangles(lod); mesh.edges(lod)                           // for physics, for a wire frame
```
All of them take `(using Arena)`. **By its size alone**, standing on zero in the middle of its bottom: `SolidShape.Box.mesh("wall", Pga3dVector(12, 2.4, 0.3))`, and so `Ramp`, `Cylinder`, `Cone` and `Ball`, which are ovals if width and depth differ. Their uv are metres, so a texture has one size on all of them. **Fronts are counter-clockwise**, uv (0, 0) is the top left corner of an image.

## Places and nodes
```scala signatures
Placement(pose: Pga3dMotor, scale = 1.0)
Placement.at(x, y, z, yaw = 0, scale = 1, pitch = 0, bank = 0)                  // what stands upright; with pitch and bank what flies
Placement.looking(from, to, bank = 0)                          // a camera
Placement.turn(yaw, pitch = 0, bank = 0): Pga3dRotor           // of a part
place.angles                                                   // back: yaw, pitch, bank; straight up or down all is yaw
Placement.anglesOf(way)                                       // yaw and pitch of what looks along a vector
new Node(name, place = Placement.id, parts = ArraySeq.empty, children = ArraySeq.empty, copies: FlatArray[Placement] | Null = null)
new MeshPart(mesh, material, use = MeshUse.Drawn, limits = LodLimits.none)      // Collision and Acoustic are never drawn
LodLimits(most = Int.MaxValue, error = Double.PositiveInfinity)                 // of the versions an import makes: LodLimits(most = 1) for no coarser ones, error in metres
Model(root); Model(mesh, material)
model.node(path): Node                                         // "wheel_fl", or "front/wheel" when a name repeats; not found: the error lists the names
model.box; model.visit(f); model.withMaterials(f)
model.notes: ArraySeq[String]                                  // what a reader or the import ignored or changed: look there first when a model is drawn wrong
```
- `place` is relative to the parent. A program that moves a part sets `place.copy(pose = …)`: a file may have scales.
- **The same `Mesh` object is one mesh on the GPU**, however many nodes hold it. Thousands of a kind: `copies`.

## A ground

`HeightMap.around(half = 3200, cell = 10)((x, z) => metres)` is a square of heights around zero, `new HeightMap(x, z, cell, heights)` one of a file. A program draws its tiles:

```scala
def land(hills: HeightMap)(using Arena): Model = {
  val grass = LinearColor(0.08, 0.13, 0.03)
  val rock = LinearColor(0.21, 0.18, 0.15)
  val soil = Material("soil", roughness = 0.95)
  val tiles = hills.tiles("land").map(_.colored((place, normal) => if (normal.y > 0.85 && place.y < 200) grass else rock))
  Model(Node("land", parts = tiles.map(MeshPart(_, soil))))
}
```

- **`hills.height(x, z)` is that of the triangles that are drawn**: for wheels, feet and trees. `hills.normal(x, z).y` tells how level it is: 1, and 0.7 on 45 degrees.
- **The tiles are parts of one node, and only so there are no cracks**: the import gives each versions of its own, whose common edges stay. A tile of 64 cells of 4 m on smooth hills has 8192 triangles,
  then 4096 at an error of 0.04 m, 2048 at 0.07, 1024 at 0.18 and 512 at 0.48; there it ends, for 256 of them are along its edges.
- Colours of vertices are as coarse as the cells. Grains, tufts and a sharp shore are a material of one's own, which has height and normal of the pixel: `ground` of the example `islands`, `scene/README.md`, 3.
```scala signatures
HeightMap.around(half, cell)(height): HeightMap
new HeightMap(x, z, cell, heights: ArrayView2dFlat[Double])
hills.tiles(name, cells = 64): ArraySeq[Mesh]
```
- **By a low sun the cells are seen in the shadows**: a triangle turned from the sun is dark up to its straight edge. At 2° over the horizon and from 60 m, cells of 10 m show
  their corners, of 5 m hardly; `islands` with 5 m: 0.03 ms, a start 5 s later.
- A ground of some km and more, whose vertices would be 0.1 mm off, is of parts that come and go: `docs/worlds.md`.

## Squares of the ground
```scala signatures
WorldCell(ix, iz, side)                                        // one of a grid whose lines go through 0; `west`, `north`, `middleX`, …
WorldCell.at(x, z, side): WorldCell
cell.cells(finer): Iterator[WorldCell]                         // those of a finer grid that make it up, row by row
CellRange(firstX, firstZ, lastX, lastZ, side)                  // those of the last column and row among them; `cells`: the nearest to 0, 0 first
CellRange.around(west, north, east, south, side): CellRange    // all that a rectangle touches
range.contains(cell); range.wider(by); range.common(other): CellRange | Null
range.contains(x, z); range.covers(square); range.overlaps(square)   // a place, on the border too; squares of any grid
range.near(x, z, reach): CellRange                             // those within so many metres; if none is, the nearest
```
For what is made, kept and shown by pieces: `prostor-region` names its cells by them.

## Materials
```scala signatures
Material(name, state = Opaque, doubleSided = false, baseColor = LinearColor.white, opacity = 1, transmission = 0, metallic = 0, roughness = 0.5, diffuseRoughness = 0, specular = 1,
  diffuseTransmission = 0, diffuseTransmissionColor = LinearColor.white, emission = LinearColor.black,
  baseColorMap = null, normalMap = null, normalScale = 1, surfaceMap = null, occlusionMap = null, occlusionStrength = 1, emissionMap = null, uv = UvTransform.identity, slot = null)
UvTransform(offset = Uv(0, 0), rotation = 0, scale = Uv(1, 1)) // scale, turn from u to v, move
new Texture(image, wrapU: Wrap, wrapV: Wrap, smooth)           // Repeat, Clamp, Mirror
MaterialSlot(name, numbers, maps)                              // a `MaterialType` of the program: `scene/README.md`, 3
```
- **Colours are linear, Rec. 709**, `LinearColor.ofSrgb(r, g, b)` of a picker; **`emission` is in cd/m²**: 1 is black by day, a white screen has some 200, a lantern thousands. A share out of 0 to 1 is refused by its name. Of maps those of colour are sRGB, all others linear. Normal maps have +Y up;
  `surfaceMap` is occlusion R, roughness G, metallic B.
- **`state`**: `Opaque`, which ignores `opacity` and alpha; `CutOut(threshold)`, leaves and fences; `Blended`, a decal or dust on a pane; `Marking(layer = 0)`.
- **Glass is `transmission` above 0**, beside any `state`; what is behind is seen times `baseColor` and its map, by channel: (0.9, 0.3, 0.01) is amber. A `doubleSided` pane has an outer side,
  its front, that mirrors the sky, and an inner one that does not: a cabin is there. No refraction, blur, coloured shadow.
- **`diffuseRoughness`**, 0 to 1, is for a dry rough thing, asphalt, concrete, soil: brighter seen from where its light comes, as a road by one's own headlamps. A dry road is colour 0.08 and 0.9,
  a worn one 0.14 and 1 (measured, roughness 0.9); without it a road at 25 m is 5 to 7 times too dark. Seen under the sky alone it changes nothing. glTF does not know it: an import leaves 0, set it by `copy`.
  What lies on such a road needs it too: a white line with 0 is darker than the road by headlamps.
- **`specular`**, 0 to 1, is how much of its reflection a thing that is no metal has, 1 as in nature: 4 % of what is before it, more at a slant. **For what a roof hides from the sky**: black plastic and leather in a cabin mirror the
  whole sky, for the engine does not know that they are hidden, and look like milk; with 0.2 or 0 they are black. What is not reflected goes into the base: `occlusion` would take the light by which the cabin is seen. It holds for all light, sky, sun, lamps and rays.
  Glass with less mirrors less and lets more through. It is `specularFactor` of glTF, kept in steps of 1/255.
- **`diffuseTransmission`**, 0 to 1, is for thin things, leaves, grass, cloth, a lampshade: this share of the light under the reflection leaves on the other side, in the base colour times `diffuseTransmissionColor`. Above 0 a thing is lit by its normals alone; at 0 a
  triangle that looks away from the sun is black whatever its normals say, as a wall has to be. **A normal that looks up stays so on the back too**: two cards of one place, one for a side, and one card with `doubleSided` are the same picture, and the one is half the work. **How to choose**: the base colour is all that a leaf sends on, back and through together: by nature some (0.10, 0.20, 0.07).
  - A leaf with its own normals and `doubleSided`: 0.5, about what a leaf does, and then both sides are alike; light seen through it is more yellow, (0.8, 1, 0.4). **Leave `baseColor` as it was**: a brighter one is a neon crown by day.
  - Upright cards with normals that look up: 0.1 to 0.3. The normals do the work, the share only says that the card is thin. The light from above nearly all comes back, so here `baseColor` 1 / (1 - share) times brighter keeps the look of the lit side.
  Crowns still shade themselves by the maps of shadows. Not for glass and what is `Blended`, where it is ignored, nor for a closed thick thing. It is `KHR_materials_diffuse_transmission` of glTF; kept in steps of 1/255.
- **`Marking`**: what lies on a surface, a road marking, a track of a tyre, a patch, a decal on a wall. It may lie in the very plane of the surface or a centimetre
  above it: none of it is lost to 30 m, 2 % to 300 m, 9 % to 500 m (measured on hills, eye at 1.2 m); `opacity` and alpha as in `Blended`; the larger `layer` is above. What writes no depth but is no layer on a solid thing,
  dust on a pane, is `Blended`. How: `scene/DESIGN.md`, section 5.

## Images
An image comes out of a file or is made by the program. A program draws one:

```scala
def roundSign(side: Int)(using Arena): Image = {
  val picture = BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB)
  val graphics = picture.createGraphics()
  graphics.setColor(Color.RED)
  graphics.fillOval(0, 0, side, side)
  graphics.dispose()
  RawImage("round sign", side, side)(picture.getRGB)
}
```

- `RawImage(name, width, height)((x, y) => argb)` takes any function: `(x, y) => noise(y * side + x)` for an `Array[Int]`. Texels that lie in a
  `MemorySegment` already are not copied: `new RawImage(name, width, height, texels)`.
- One of a file is `new EncodedImage(name, FileMemory.read(path))`: PNG, JPEG, DDS or KTX2 as it is in the file.

## Memory: who frees what
**Only an `Arena` is closed, by whoever opened it**; a program that keeps models holds it in its `CloseableScope`. `Model`, `Mesh` and `Image` have
no `close()`: they are data in the arena that a reader, the import or `Mesh.apply` was given (`using Arena`). **One arena a model**, or a set of
models that go together and may share meshes. It is `ofShared` or `ofAuto`, since other threads read it; `ofConfined` is refused by name. Reading
after the close is an exception of FFM, but a native call is not protected: nobody closes an arena while the import works. A scene copies what it
needs, so the arena may be closed after `scene.add`.

**A file goes beside the heap**, by `FileMemory.read(path)`: a gigabyte of textures in arrays gives pauses of 36 to 114 ms with the default collector, G1; this way they are of 2 to 10 ms.

## What it costs
A vertex is 28 bytes, 4 more with colours; indices are 2 bytes up to 65 536 vertices, else 4. A mesh of 3.8 million indices is checked in 4 ms: an index too large or a place that is not finite is refused, not drawn.
Vertices belong within 1 km of the origin of their mesh.
