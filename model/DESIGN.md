# prostor-model: how it is made

For who changes the module, a reader or the import; how to use it is in `README.md`. Readers, `prostor-gltf` or one of a program, make a `Model`, `prostor-import` turns it into a prepared one of the same type; scene, physics and
sound read it. Stands on `pga3d`, `pga3dgeom`, `matrix`, `flatarray`.

`ofConfined` is refused by name for a model, since other threads read it.

## Meshes

```scala
final class PositionStream(val memory: MemorySegment)              // 12 bytes a vertex: 3 × f32, metres
final class SurfaceStream(val memory: MemorySegment)               // 16: normal 2 × snorm16, tangent snorm16 + snorm15 + sign, uv 2 × f32
final class ColorStream(val memory: MemorySegment)                 // 4: RGBA8, linear, multiplies the base colour
final class IndexStream(val memory: MemorySegment, val wide: Boolean)

final class Mesh(val name: String, val positions: PositionStream, val surface: SurfaceStream, val hasTangents: Boolean,
                 val colors: ColorStream | Null, val indices: IndexStream, val lods: ArraySeq[MeshLod],
                 val missing: MissingVersions | Null = null, val bones: BoneStream | Null = null, val meshlets: Meshlets | Null = null) {
  val box: Pga3dAABB
  val sphere: Pga3dSphere                                          // the centre of the box, the farthest vertex
  def triangles(lod: Int): FlatArray[Pga3dTriangle]                // a copy on the heap, for physics and sound
  def edges(lod: Int): FlatArray[Pga3dEdge]                        // each once, for a wire frame
  def transformed(affine: ArrayView2d[Double])(using Arena): Mesh   // 4 × 4, may mirror and shear
  def colored(color: (Pga3dPoint, Pga3dVector) => LinearColor)(using Arena): Mesh   // of each vertex, by its place and normal
}
final case class MeshLod(firstIndex: Int, indexCount: Int, error: Double)
```

- **28 bytes a vertex** against 44 with plain floats. Two blocks, because depth and shadows read positions alone (cut-outs add uv). Normal and tangent are
  octahedral. One format: vertices are pulled by the shader, a second would be a branch in each. Positions are not quantised: 16 bits over a large
  mesh err by 10.6 mm; uv are not halves: tiled ones lose texels. **uv (0, 0) is the top left corner** of an image; fronts are counter-clockwise.
- A stream is one small class: `allocate(count)`, `size`, `set(i, …)`, `x(i)`… and the same by whole points and vectors, which cost no memory once
  compiled; the only place that knows the offsets. Readers, the import, `Mesh.apply` and vertices written this frame all use it.
- `OctahedralNormal` packs; the shared GLSL has its other half. It errs by at most 6.5e-5 rad for a normal, 9.9e-5 for a tangent. A vector of no
  length, the normal of a vertex with nothing but degenerate triangles, becomes +z. The bitangent is `sign × cross(normal, tangent)`.
- **Indices** are 16-bit up to 65 536 vertices, else 32-bit; `IndexStream.allocate(indexCount, vertexCount)` decides. One multi-draw binds one index
  type, so the scene either doubles its buckets or widens on upload: its choice, by measurement.
- **The constructor checks**: every index is below the vertex count, positions are finite, sizes and ranges agree, a version holds whole triangles,
  errors do not decrease. Therefore neither the driver nor meshoptimizer ever sees a wild index. With the bounds it is 4 ms for 3.8 million indices
  of 0.6 million vertices, 97 ms if that is the first thing a JVM does. Not checked: vertices belong within 1 km of the origin of their mesh (a step
  of `Float` is 0.06 mm there). A narrow `IndexStream` itself refuses an index that would lose its high bits.
- **Meshlets** are an option: `Mesh.meshlets`, null for a mesh that is not cut, 32 bytes a piece, each a range of the indices of one version with a ball, a cone and the least height of a triangle. The constructor checks that the pieces of a version are all of its triangles, once, and that a mesh with bones has none. `colored` keeps them, for places and indices are the same; what moves vertices or joins meshes, `transformed`, `joined`, `ofVersions`, `onBones`, gives a mesh that is not cut: the import comes after them. `docs/meshlets.md`.
- `transformed` multiplies the errors by the largest stretch of the map. Its result lives in the given arena alone.
- `VertexBounds` finds the box and the sphere of positions again whenever they move, without an object.
- **LODs.** Versions of one mesh share its vertices: a version is a range of indices and its **error**, in metres of the mesh's own space: where they
  are a pixel, it looks as the first version does. The import measures it, turned normals and moved uv with it; 0 for the first. Vertices are ordered
  by the coarsest version that uses them, so a coarse version reads a prefix (good for streaming). **The model gives numbers and no policy**: a helper
  above chooses, or the program (decision 25); `error × scale ≤ distance to the sphere × permitted angle` needs no more.
- **`SolidShape` is made by its size and not by stretching a shape of 1 m**: normals stay right, uv stay metres and start at the lower edge of a side, and a round one has as many sides as its size asks for, 16 to 128,
  so that a chord is 2.5 mm from its arc up to 8 m of a radius. A box, a ramp, a cylinder or a cone takes 0.01 to 0.06 ms warm, a ball of 32 sides 0.9 (load of the machine 50).
- **Versions drawn by an author** have other vertices, materials, even another number of parts, so they are nodes and not versions of a mesh: `NodeLod` with `childrenAreVersions` (`scene/DESIGN.md`, 4).

## Nodes

```scala
final case class Placement(pose: Pga3dMotor, scale: Double = 1.0) derives FlatDoubleSerializer {      // scale > 0, applied before the pose
  def apply(point: Pga3dPoint): Pga3dPoint
  def *(child: Placement): Placement
  def toMatrix: ArrayView2dFlat[Double]
}
final class Node(val name: String, val place: Placement = Placement.id, val parts: ArraySeq[MeshPart] = ArraySeq.empty, val children: ArraySeq[Node] = ArraySeq.empty,
                 val copies: FlatArray[Placement] | Null = null)                                       // parts drawn at each of them
final class MeshPart(val mesh: Mesh, val material: Material, val use: MeshUse = MeshUse.Drawn, val limits: LodLimits = LodLimits.none)
enum MeshUse { case Drawn, Collision, Acoustic }
final class Model(val root: Node, val notes: ArraySeq[String] = ArraySeq.empty) {
  def node(path: String): Node                                     // "wheel_fl", or "front/wheel" when a name repeats
  def visit(f: (placeInModel: Placement, node: Node, part: MeshPart) => Unit): Unit                    // copies one by one
  def withMaterials(f: Material => Material): Model
}
final class AffineSplit(val place: Placement, val rest: ArrayView2dFlat[Double]) {                     // of a node, for readers of files
  def child(translation: Pga3dVector, rotation: Pga3dRotor, scale: Pga3dVector): AffineSplit
  def child(affine: ArrayView2d[Double]): AffineSplit
}
final class RestBaker(using Arena) { def bake(mesh: Mesh, rest: ArrayView2d[Double]): Mesh }
```

- `place` is relative to the parent, and so is what a program sets when it moves a part: `place.copy(pose = …)`, for the scale is seldom 1 where a
  file has scales. Not found or ambiguous: the error lists the names.
- **The same `Mesh` object is one mesh on the GPU**, however many nodes hold it. Thousands: `copies`, 72 bytes each, no objects.
- **A scale that is not uniform, a mirror or a shear is baked.** `AffineSplit` gives a node a `Placement` and a rest `R` of determinant 1 or −1;
  the rest goes into the meshes (`transformed`: winding, normals, sign of the tangent follow) and on to the children, so the model at rest is
  exact and its parts still move. A reader starts from `AffineSplit.id` and calls `child` on its way down. A node that is flattened, by its own
  scale or by all of them together over 1e9 times, is refused. **The authored rotation stays**: under a parent's rest `R` a node
  `T·Q·S` turns by `U·Q·Uᵀ`, where `U` is `R` without its stretch, which is `Q` itself when `R` only stretches; signs and ratios of `S` go into the new rest. So a
  mirrored wheel is not upside down when a program sets its pose. A node given as a matrix takes the rotation from its polar decomposition, its
  mirror is along x.
- `U` is by `Pga3dRotor.nearestTo`, which refuses what is flattened over 1e9 times. The rotation nearest to `R·Q·R⁻¹` was here before: that has the square of the ratio of `R`, and a tree of four
  arbitrary matrices was refused.
- `RestBaker` gives a mesh one copy for all rests equal within 1e-5 (exporters write 1.00000024), not one a node; a uniform rest within that is no
  rest. The children still get their rest unrounded, so the noise is not lost on the way down but baked once it matters. For `copies` a mesh each is
  absurd: the scale that `AffineSplit` found, which is the cube root of |determinant|, and a note; mirrored ones share one mesh mirrored in x
  (`AffineSplit.mirrorX`), in a child of the node, so they move with it.
- **Bones are a stream**, `BoneStream`: four numbers of 16 bits and four shares of 16 bits a vertex, null for a mesh that does not bend. Shares of 8 bits would move a vertex between
  bones 1 m apart in steps of 4 mm. A bone takes a vertex as it lies, so at rest all are `Placement.id` and no inverse matrices are kept; two bones a vertex cost what four do, for one format is one shader.
- **Vertices of a frame** (tyres, cloth): the scene hands out a `PositionStream` and a `SurfaceStream` in ordinary memory and copies them; indices and material
  come from an ordinary `Mesh`, the scene finds the bounds.
- `notes`: what a reader or the import ignored or changed, in words. Look there first when a model is drawn wrong.
- `ModelException(file, place, problem)`: what a reader or the import refuses.
- `ModelFiles`: how a reader opens its files, so that a cache knows of them.

## Materials and images

```scala
final case class Material(name: String, state: MaterialState = MaterialState.Opaque, doubleSided: Boolean = false,
  baseColor: LinearColor = LinearColor.white, opacity: Double = 1, transmission: Double = 0, metallic: Double = 0, roughness: Double = 0.5, diffuseRoughness: Double = 0,
  specular: Double = 1, diffuseTransmission: Double = 0, diffuseTransmissionColor: LinearColor = LinearColor.white,
  emission: LinearColor = LinearColor.black,                                             // cd/m²
  baseColorMap: Texture | Null = null, normalMap: Texture | Null = null, normalScale: Double = 1,
  surfaceMap: Texture | Null = null,                               // occlusion R, roughness G, metallic B
  occlusionMap: Texture | Null = null, occlusionStrength: Double = 1, emissionMap: Texture | Null = null,
  uv: UvTransform = UvTransform.identity, slot: MaterialSlot | Null = null)
enum MaterialState { case Opaque; case CutOut(threshold: Double); case Blended; case Marking(layer: Int = 0) }
final case class UvTransform(offset: Uv = Uv(0, 0), rotation: Double = 0, scale: Uv = Uv(1, 1))        // scale, turn from u to v, move
final case class MaterialSlot(name: String, numbers: Map[String, Double], maps: Map[String, SlotMap])
final case class SlotMap(texture: Texture, role: MapRole)                                              // Color, Normal, Data
final class Texture(val image: Image, val wrapU: Wrap, val wrapV: Wrap, val smooth: Boolean)          // Repeat, Clamp, Mirror
sealed trait Image { def name: String }
sealed trait SourceImage extends Image                                                                 // what the import prepares
final class EncodedImage(val name: String, val bytes: MemorySegment) extends SourceImage               // PNG, JPEG, DDS or KTX2, as in the file: FileMemory.read(path)
final class RawImage(val name: String, val width: Int, val height: Int, val texels: MemorySegment) extends SourceImage   // RGBA8, rows from the top
final class TexelImage(val name: String, val width: Int, val height: Int, val format: TexelFormat, val srgb: Boolean,
                       val levels: ArraySeq[MemorySegment], val content: String | Null = null) extends Image     // Rgba8, Bc1, Bc2, Bc3, Bc5, Bc7
```

- The constructor of `TexelImage` checks that each level is as long as its size and format ask. `content` names its texels: equal names, equal texels; the import gives it.
- **The constructor of `Material` checks**: shares from 0 to 1, light 0 and more and no longer than a `Float`. Checked by each user, a roughness of 1.5 was told by the import and a `specular` of 1.2 only by the scene, after seconds of work, and a `metallic` of 2 by nobody.
- Colours are linear, Rec. 709; `SrgbCurve` of `gametools-mathutil` is the one formula of sRGB, the shaders have theirs in `VulkanSignal`. The texels of colour maps are sRGB, of all others linear; a `TexelImage` says it itself. Normal maps: +Y up, as in glTF.
- `occlusionMap` and its strength live until the import, which packs `1 + strength × (o − 1)` into R of `surfaceMap`. A scene refuses a
  `SourceImage` and names the import.
- **Glass** is `transmission` (t) above 0 beside any `state`: the scene draws it in the blended pass, a `CutOut` one still with its holes. `Opaque`
  ignores `opacity` and the alpha of the map: they count as 1. `Blended` with t = 0 is a decal, whose reflection fades with it. With F the
  reflection of Fresnel: colour = opacity × (specular + (1 − F) × (1 − t) × diffuse), background × (1 − opacity × (1 − (1 − F) × t × (1 − metallic)
  × base colour)), channel by channel; never more light than came. A `doubleSided` pane has an outer side, its front, and an inner one: seen from its back it darkens and passes
  light the same, and lights glint on it, but the sky is not mirrored, for a cabin or a room is there. Refraction and blur of what is behind are not done.
  - **The base colour is what a pane lets through seen straight on**, at a slant the same: the longer way through the glass, the colour to the power 1/cos inside it, is left out. By n = 1.5 the power is 1.06 at 30°, 1.22 at 60° and 1.34 at most:
    0.5 is 0.43 at 60°, where the reflection takes 9 % already and at 80° 39. It would have to be paid by the grey windscreen too, or a pane that gets a hue would jump.
- **`diffuseTransmissionColor` is a part of the base colour**, not a colour by itself as in glTF: so one map colours both sides, a leaf never sends on more than its base colour, and neither a map nor a row grows.
- **The normal of a thin thing is mirrored in its triangle where it looks away from the eye**, and else believed; the winding has no say. glTF turns the normal of a back round, and what has no share keeps to that. For a leaf whose normal is that of its triangle the two
  are the same. Turned round, grass whose normals look up was lit from below on its back; never touched, a leaf with its own normals sent back the same to both sides, more than came.
- **`slot`** names a `MaterialType` of the program (decision 18) with its numbers, scalars only, and maps; the import prepares the maps by their
  `role`. The standard fields stay filled: rays, and a renderer that does not know the name, use them.

## What physics and sound take

- `visit` + `mesh.triangles(lod)` + `material.name`; nobody needs the scene. Parts marked `Collision` or `Acoustic` are never drawn. Sound takes
  `Acoustic` parts, else `Collision`, else the last LOD, never the full mesh; its own table turns names of materials into acoustic ones.
