# prostor-gltf: how it is made

For who changes the module; how to use it is in `README.md`. glTF 2.0 into a `Model` of `prostor-model`. Tangents, LODs and images are the work of `prostor-import`.

The dense rock below, 1.26 million triangles, takes 0.4–0.5 s when it is the first thing a JVM does and 0.07 s later; of the 75 MB that `maxBytes` counts 33 are its mesh (Ryzen
5950X, load 14 of 32).

## A reader of our own, over jsoniter-scala (looked up on 2026-12-23)

| Option | Size, dependencies, licence, activity | Verdict |
|---|---|---|
| JglTF 3.0.1 (31 August 2026) | 392 KB, two more modules, Jackson databind; MIT; alive | its own tree of classes to translate, `ByteBuffer`, glTF 1.0 |
| Assimp through LWJGL | native, many formats | loses extensions; C++ parsers of hostile files in our process |
| ujson 4.4.3 (February 2026) | 730 KB in three jars; MIT | works; an untyped tree |
| **jsoniter-scala 2.45.0** (2 December 2026) | 360 KB, no dependencies, macros at compile time; MIT; alive | **taken**: case classes, unknown fields skipped |

Tried with our compiler flags on Scala 3.9.0: five million nested brackets, a truncated file, a number too large and a wrong type each give an
exception, not a stack overflow. `extras` may be any JSON: a codec by hand keeps its bytes, the derived one fails on it.

## What is read

- The scene named by `scene`, else the first, else all roots; a note names the others. Triangles, strips, fans, with or without indices; every
  component type; sparse accessors, and those without a buffer view (zeros); base64 URIs; `.glb`. Missing normals become flat ones, as the
  specification asks (vertices are split). Axes are ours already, the front looks along +z.
- The root of the model is a node of ours with the name of the file, `car.glb`: with its extension, since a node is often called as its file.
  What has no name is called `node 12`, `mesh 3`, `material 3`; one of several primitives is `body/1`. **Primitives that differ only in material are
  one `Mesh`**, so one call draws them (the 98 spheres of `MetalRoughSpheresNoTextures`); its name is that of the first.
- `KHR_mesh_quantization`; `KHR_materials_emissive_strength`; `KHR_materials_transmission` into `transmission`, whatever the `alphaMode`, but by its
  factor alone: with a `transmissionTexture`, a mask of windows, it is ignored with a note. `KHR_lights_punctual` is not read: a note says so, and a file that requires it is refused.
- `KHR_materials_specular` by its factor alone. Its map, in A, has no place: A of a surface map is free in those the import packs, but one of a file with blocks stays as it is and may hold anything there, so it would take a field of `Material`
  and a flag of the row. The factor is taken beside a map, where `transmissionFactor` is not: 1, the usual one, is what was drawn before. The colour: `view/DESIGN.md`, `brdf`.
- `KHR_materials_diffuse_transmission`: its colour stands by itself, ours is a share of the base (`model/DESIGN.md`), so it is divided by the base colour and cut at 1. Its share has a map as `transmissionTexture` does, and is treated alike: taken by the
  factor alone, the solid parts would let light through.
- `KHR_texture_transform`. Its rotation is negated: the GLSL of the extension turns from u towards v, as `UvTransform` does, but its words and its
  sample file from v towards u, and these are followed.
- `MSFT_texture_dds`: the DDS is taken, not the PNG beside it, and its blocks stay as they are (`import/README.md`, "Files with blocks"). A DDS that stands where
  a PNG should is taken too.
- `EXT_mesh_gpu_instancing` into `copies`. What is baked elsewhere goes into their placements here, so an uneven scale becomes the mean one, with
  a note; mirrored copies stand in a child, `rock mirrored`. A million copies take 3–4 s.
- **A material has one set of uv and one transform of it, those of its first map**: base colour, normal, surface, occlusion, emission. A map of
  another set is dropped (usually the occlusion), another transform is ignored, both with a note.
- `extras`, the custom properties of Blender: `prostor_material` on a material names its `slot`, its numeric neighbours are the `numbers`, anything
  else there (a colour is an array) is left out with a note; `prostor_use` on a node is `collision` or `acoustic`, `prostor_lods` and `prostor_lod_error` are its `LodLimits`.
- Emission is in cd/m² by the specification, so a factor of 1 is black by day. Files made by eye need `withMaterials`.
- Left out with a note: skins (the mesh stands as its vertices lie, moved by its node, though a skin would ignore the node), morphs,
  animations, cameras, points and lines, unknown optional extensions.

## What is refused, and how

One exception, `ModelException(file, place, problem)`, shared with the import: `car.glb: node 12 'wheel_fl' / mesh 3 / primitive 0 / POSITION:
accessor 7 ends at byte 9216, its buffer view has 8192`.

- Any extension in `extensionsRequired` that is not listed above. Draco, meshopt, KTX2 and WebP are named together with the way out ("write it again
  with gltf-transform, without compression"). Their decoders would bring natives here; look again if real files need them.
- `filesOf` reads the JSON alone, of a `.glb` by the length in its head, so gigabytes behind it cost nothing. It tells all that the file names and not what `read` would open: the PNG beside a DDS is for other programs, and a copy is to be whole.
  It resolves URIs as `read` does, so one that leaves the folder is refused by both.
- Not refused: a factor out of its range. Other programs write such files and show them, so it is brought to the nearest that `Material` takes, with a note. Before that a roughness of 1.5 passed or was refused by whether there was a normal map.
- Broken references, an index not below the vertex count, numbers that are not finite, a node with two parents or a cycle, a tree deeper than 256. A
  scale of 0 only skips the subtree, with a note. A URI that, percent-decoded, leaves the folder, is absolute or has a scheme but `data`.
- **Bombs**: all that is allocated for the file, itself and its buffers included, is summed and compared with `maxBytes` before it is taken:
  `LimitedArena` stands before the arenas, so what is baked for a node counts too. The same accessor under a thousand different primitives counts a
  thousand times. The heap of the parsed JSON is not counted: at most 23 bytes for a
  byte of text in four files made to try it.

**The module has no natives, so no file can crash the JVM here**: `GltfBytes` hands out slices of `MemorySegment`, whose bounds FFM checks. Files
are read, not mapped: a mapped one cut short may kill the process inside a native call. What goes further has passed the constructor of `Mesh`. The
proof is a test: 20 000 spoilt copies of small valid files, seed 42, give a `Model` or a `ModelException` and nothing else. Links of the file
system are followed: only URIs are held in the folder.

**Classes.** `GltfReader` joins them. The file: `GltfContainer` (the parts of a `.glb`), `GltfFolder` (URIs), `GltfBytes` (buffers and views),
`GltfAccessors` and `GltfAccessor` (numbers of any type), `ByteLimit`, `LimitedArena`. The model: `GltfNodes`, `GltfCopies`, `GltfMeshes` with
`GltfPrimitive`, `GltfCorners` and `TriangleMode`, `GltfMaterials` with `GltfMaps` and `GltfTextures`. `GltfPlace`: the path in errors and notes. The package `json`:
`GltfFile` and its parts, the JSON as it is. None is closed: the file lives in an arena inside `read`.

## Test models

| Where | What | Licence |
|---|---|---|
| made by the tests | boxes in every layout, broken files; later, with the import, a sphere with bumps of any number of triangles, so their size in pixels is set | ours |
| in the repository, from Khronos | `SimpleInstancing` (7 KB), `BoxVertexColors` (2 KB), `MetalRoughSpheresNoTextures` (291 KB) | CC0 |
| fetched, Khronos glTF-Sample-Assets | `NormalTangentTest`, `TextureTransformTest`, `TransmissionTest`, `ToyCar`, `Lantern`, `FlightHelmet` | CC0 |
| fetched, the same | `NegativeScaleTest`, `OrientationTest`, `NormalTangentMirrorTest`, `AlphaBlendModeTest` | CC-BY 4.0 |
| fetched, Poly Haven, **the dense one** | `coast_rocks_02`: 1 260 423 triangles, 50 m across, 35.9 MB; 3 × 3 of it are 11 million; foliage: `island_tree_01` | CC0 |

`tools/models` fetches those of the list `tools/models.txt` (SHA-256, licence, URL) into `.tools/models`; the tests that need an absent file are
cancelled. On 2026-12-23 seven of the files, the dense one among them, were compared with trimesh 5.2.6: equal numbers of triangles, areas and signed
volumes equal in seven digits; the bounds of the quantized `Lantern` lie within 3e-5 of the plain one.
