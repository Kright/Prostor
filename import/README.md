# prostor-import

A model of a reader in, a prepared one out, of the same type: coarser versions (LODs), tangents, mips, compressed images; and a cache of all that on the disk. How it is made, measured and what was rejected:
`DESIGN.md`, for who changes this module.

**In a `ProstorApp` nothing of it is called**: `app.load` and `app.build` do it beside the loop. How a model of your own reader gets into the cache is below, "A reader of your own". By hand:

```scala
def load(file: Path, executor: Executor, cache: ModelCache)(using Arena): Model =       // 5 s for the first time, 0.1 after
  cache.load(ModelSource.whole(file)(files => GltfReader.read(file, files)), executor)  // `files` tells the cache which files must stay as they are

def loadAlways(file: Path, executor: Executor)(using Arena): Model =
  Using.resource(Arena.ofShared()) { raw =>                                             // of the file, until all is prepared
    ModelImport.prepare(GltfReader.read(file)(using raw), executor)                     // into the arena of the caller
  }
```

`ReadmeSuite` compiles and runs it.

```scala signatures
ImportSettings(compress = true, meshlets = false, maxImageBytes = ImportSettings.defaultImageBytes)     // one value for all that follows
ModelImport.prepare(model, executor, settings = ImportSettings(), cache: ImageCache | Null = null, tell = (_, _) => ()): Model
new ModelCache(folder, maxBytes = ModelCache.defaultBytes)     // 20 GB; folder/models and folder/images
ModelSource(key, version, file = null)(read)                   // by code of yours
ModelSource.whole(file, version = 0)(read)                     // all of a file; `new ModelReaders().source(file)` of prostor-loading is what `app.load(file)` loads
cache.load(source, executor, settings = ImportSettings(), tell = (_, _) => (), needs = _ => ()): Model   // needs: hears of each file before it is looked at
cache.prepare(source, executor, settings = ImportSettings()): Unit         // for a tool that does it beforehand: load with the same settings will find it
cache.trim(): String | Null                                    // deletes what was used longest ago, beyond the bound; the engine calls it by itself
```
- **It returns when all is done**, on the thread of the caller and on those the executor has free. `tell` hears of every image and mesh that is ready, and of how many.
- **All of the result lies in the given arena**, `ofShared` or `ofAuto`. After `scene.add` it may be closed.
- What cannot be prepared is a `ModelException` with the material or mesh and the name of the image. What was changed or left out is in `model.notes`: **look there first when a model looks wrong**.
- `compress = false` is for devices without BC, `device.has(TextureCompressionBc)`: the same images in RGBA8, at four times the memory, 21 MB for 2048².
- **A model whose images take more than `maxImageBytes`, 4 GB, unpacked is refused**: 64 of 4096². More: `maxImageBytes` here, of `ProstorApp` or of a loader. The limit of `GltfReader.read`, 4 GB too, is of the files and meshes: a `ModelReader` of yours for `.glb` gives it another.

## What it makes of a model
- **Meshes**: versions with half the triangles each, down to where they show; each has its `error` in metres, by which the scene chooses; an open border has moved by no more either, so a disc in a rim shows less than a pixel between them, and nothing if they share corners. **A mesh that comes with LODs keeps them.** Fewer or none for one mesh by the `limits` of its `MeshPart`: a flat sign with a text, a fence that breaks early. Leaves go on as fewer and larger
  leaves, down to some 128, if they are 32 or more loose flat pieces under materials that are all cut out or double-sided. **A meadow of cards in one mesh stays as it is**, and so do hedges: hide it beyond some distance.
- **Seams**: parts of one node do not crack; different nodes that touch may. So what touches goes into one node.
- **Meshlets**, with `ImportSettings(meshlets = true)` alone: each version of a drawn mesh is cut into pieces of 64 vertices and 124 triangles at most, `Mesh.meshlets`, for scenes that leave pieces out (`docs/meshlets.md`). Not cut: meshes with bones, those for
  collision or sound alone, and those with over 10 200 triangles in one place. The import does not know which materials move vertices: whoever draws must not trust the bounds there.
  The price: a tenth more time a mesh, up to a half for one of a million triangles; 2 to 3 % more bytes; drawn whole, as where nobody culls, some 6 % more vertices are transformed, 15 % at most.
- **Images**: colours BC7, normals BC5, the surface map BC7 with the occlusion in R; mips are averaged as light. What a normal map loses in its mips goes into the roughness, so far surfaces do not glitter.
- **What went into the texels is 1 in the material**: `normalScale`, `occlusionStrength`, with a normal map `roughness`.
- A program's own images, `RawImage`, are taken as if they were decoded. A `TexelImage` is taken as prepared.

## Files with blocks
`new EncodedImage("road.dds", FileMemory.read(path))` in any map: its blocks and mips go to the device as they are, neither unpacked nor packed again. 180 files of 2048², 960 MB, are there in 0.7 to 1.3 s.
- **DDS** with BC1, BC2, BC3, BC5 or BC7, and **KTX2** without supercompression. Refused by name: cubes, volumes, arrays, DXT2 and DXT4, KTX2 with zstd or Basis.
- **Colour or number is said by the map**, as for a PNG, not by the file: an old DDS does not tell, a new one is often wrong.
- Normals are x and y in R and G, +Y up. Not turned: DXT5 with x in the alpha, and those of DirectX, whose y goes down.
- One level alone gets mips and becomes BC7; a BC7 with one level stays and shimmers. A cut-out in blocks grows bald in the distance, and occlusion beside such a surface map is left out, with a note.
- Without BC all but BC7 are unpacked, 4 to 8 times the memory; a scene refuses BC7 there by name.

## Prepared models
A model is made once, seconds, and then read from the cache:

| | made, 1 thread; 16 | read again |
|---|---|---|
| four models, 1.4 million triangles, 29 images | 5.4 s with images from the cache | 0.12 to 0.17 s |
| `FlightHelmet` of `tools/models`, 95 000 triangles, 15 images | 10.7; 1.0 s | 0.12 s on the Steam Deck |

- With `meshlets` and without, with `compress` and without, a model is another file each: a program that asks for the other one prepares it once more. The images are shared.
- An edited model takes the place of the one before: the cache knows files by their contents, those that the reader opens by its `ModelFiles`.
- **A folder may be cleared at any time but while a program loads**: `~/.cache/prostor/models` and `images`. Beyond its bound it deletes what was used longest ago, never what this run has used, and only files of its own.
- A tool may prepare models beforehand by `cache.prepare`; for devices without BC once more with `compress = false`, and for an app with `hasMeshlets = true` with `meshlets = true`: a file of other settings is not found, and all is made again without a word.
- **Several that ask for one model at once** get it from the one that makes it.
- **A model with bones is not kept**: `app.load` prepares it in each run, with a note; `cache.prepare`, `LeveledModel.open` and a `PartFile` refuse it.
- A part of a model, coarse versions and small mips first, is read by `cache.open(source, executor)`, a `PackedModel`, and its `readLevels(packed.levelsFor(grain), …)`: `docs/worlds.md`.

### A reader of your own
**Files of a format of your own that open by their path** are the matter of a `ModelReader`: `loading/README.md`. This is for the rest: a part of a file, a model made in code.

A `ModelSource` is a model that the cache finds again, and how it is made when it does not. `read` is called on another thread, only when nothing is there or something has changed:
```scala
def partOf(car: Path, part: String): ModelSource =
  ModelSource(key = part, version = 3, car)(files => CarPack.read(files.read(car), part))      // one file, as many models as it has keys

def ring(seed: Int): ModelSource = ModelSource(s"my game/ring $seed", version = 1)(_ => ringOf(seed))   // made in code, of no file

def loadCar(app: ProstorApp, car: Path): LoadedModel = {
  app.load(ring(seed = 7))
  app.load(partOf(car, "body"))                                                                // so do `PartFile` of a world, `LeveledModel.open`, `cache.prepare`
}
```
- **`version` is that of your code**, which the cache cannot see: add 1 when `read` gives something else for the same file. The new model takes the place of the old.
- **`key` tells the models of one file from each other**, and all that `read` depends on beside its files goes into it: a seed, a colour. Without a file it begins with the name of your program, for all of them share `~/.cache/prostor`.
- **`files.read(path)`** gives the bytes and tells the cache of the file; a library that opens files itself: `files.needs(path)` before, `files.opened(path, bytes)` after. A file that nobody told of may change unseen, and if it is `file` itself
  nothing is kept: a note in `model.notes`, an error of `cache.prepare`.
- Images are shared by all models that have them, on the disk and on the card; a mesh that is in two models is in both files.

## What to know
- **It is slow the first time**: 1 s for an image of 2048² on one thread, 3.4 s for a mesh of 1.3 million triangles, which is one job on any number of threads. Faster: threads for the executor, DDS files, a mesh cut into parts.
- A mesh with over 10 200 triangles in one place gets no versions and no tangents, with a note. Nor does a mosaic, each triangle of another colour.
- Alpha 255 comes back as 254 of BC7: compare with less than 1.
- Refused: a side over 16 384 texels, CMYK, a JPEG in over 100 scans. A cut-down JRE needs `java.desktop`.
- Textures need no power of two; maps of one material may differ in size.
