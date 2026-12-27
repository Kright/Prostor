# prostor-gltf

glTF 2.0, `.glb` or `.gltf` with the files beside it, into a `Model` of `prostor-model`. A game calls `app.load(Path.of("car.glb"))` and nothing of this. How it is made, tested and what it was chosen from:
`DESIGN.md`, for who changes this module.

```scala
def loadTree(file: Path)(using Arena): Model = {
  val model = GltfReader.read(file)
  model.notes.foreach(println)                                     // "material 3 'bark': KHR_materials_clearcoat ignored"
  model.withMaterials(m => if (m.name.contains("leaves")) m.copy(state = MaterialState.CutOut(0.5)) else m)
}
```

`ReadmeSuite` compiles and runs it.

```scala signatures
GltfReader.read(file, files = new ModelFiles(), maxBytes = 4L << 30): Model   // on the caller's thread; files hears of each file, maxBytes is of all that the file makes us take
GltfReader.filesOf(file): ArraySeq[Path]                          // itself first, then all buffers and images that it names, there or not: what goes with it into a copy or a build
```
Images stay encoded: tangents, LODs and mips are the work of `prostor-import`, `ModelImport.prepare` or `ModelCache`. A million triangles take 0.07 s, half a second when it is the first thing a JVM does.

## What comes out
- **`model.notes` tells in words what was left out or changed. Read it first when a model looks wrong.**
- The root is a node of ours with the name of the file, `car.glb`; what has no name is called `node 12`, `mesh 3`, `material 3`. The front looks along +z, as the camera of the engine does.
- Triangles of any layout, quantized and sparse ones too; the colours of vertices; copies by `EXT_mesh_gpu_instancing`. Missing normals become flat ones.
- A number out of its range, `metallicFactor` 2, is taken as the nearest that a `Material` may have, with a note; a base colour above 1 stays.
- **Lamps shine by day only if you say so**: emission is in cd/m² by the specification, so a factor of 1 is black by day. `KHR_materials_emissive_strength`, or `withMaterials`.
- Glass is `KHR_materials_transmission`, by its factor; with a texture of it, a mask of windows, it is ignored with a note.
- `KHR_materials_specular` by its `specularFactor`, into `specular`; its colour and its maps are left out with a note.
- `KHR_materials_diffuse_transmission`, leaves and cloth, into `diffuseTransmission`: the map of the base colour colours both sides, and the light that comes through is no brighter than it; a note says where the file wants more. With a
  `diffuseTransmissionTexture`, or blended, it is ignored with a note.
- A material has one set of uv and one transform, those of its first map: base colour, normal, surface, occlusion, emission.
- DDS beside or in place of a PNG are taken with their blocks ([`import/README.md`, "Files with blocks"](../import/README.md#files-with-blocks)).
- **From Blender**, custom properties: `prostor_material` on a material names a `MaterialType` of your program, numbers beside it are its `numbers`; `prostor_use` on a node is `collision` or `acoustic`: such parts are not
  drawn. `prostor_lods` on a node is the most versions an import makes of its mesh, 1 for no coarser ones, `prostor_lod_error` the most metres they may be off.
- **Left out, with a note**: skins, morphs, animations, cameras, lights, points and lines, unknown optional extensions.

## What is refused
A `ModelException` names the file, the place and the problem: `car.glb: node 12 'wheel_fl' / mesh 3 / primitive 0 / POSITION: accessor 7 ends at byte 9216, its buffer view has 8192`.
- **Compressed files: Draco, meshopt, KTX2, WebP and AVIF, where the file requires them.** Write it again with gltf-transform, without compression. So is any other extension that a file requires and that is not named here.
- Broken references, numbers that are not finite, a file that would take more than `maxBytes`, a path that leaves the folder of the file. A file you do not trust cannot crash the JVM here.
