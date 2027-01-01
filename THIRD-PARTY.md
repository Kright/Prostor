# What of others is in Prostor, and what a game has to pass on

Prostor is under the [MIT licence](LICENSE). **A closed, paid game may be made with all that is listed here**: nothing asks for its sources, for money or for a permission.

**To ship a game, put one file with it: [`NOTICES.txt`](NOTICES.txt)**, beside the program or behind a button "Licences". The authors ask for no more than that their names and licences go with their work, and all of them are in it, also when jars are packed into one.
It lies in the jar of `prostor-natives` too, `META-INF/licenses/prostor-natives/NOTICES.txt`. It is for the versions below: a newer LWJGL or a library of your own has texts of its own.
- **Java**, if you pack it with the game, is not ours: leave its folder `legal` as it is.
- No name of an author or a project here may be used to advertise the game.
- The two fonts may be handed on with a program, not sold by themselves; a font made of them stays under their licence.

## What a program gets
By `prostor-engine`, if nothing else is said. Texts, authors and years are in `NOTICES.txt`.

| Library | Version | What for | Brought by | Licence |
|---|---|---|---|---|
| [LWJGL](https://github.com/LWJGL/lwjgl3): `lwjgl`, `lwjgl-vulkan`, `lwjgl-vma`, `lwjgl-spvc`, `lwjgl-glfw`, `lwjgl-shaderc`, `lwjgl-stb`, `lwjgl-meshoptimizer`, `lwjgl-ktx`, `lwjgl-sdl` | 3.4.3 | the way from Java to the libraries below | `natives`, `vulkan`, `glfw`, `glsl`, `text`, `import`; `lwjgl-sdl`, and `lwjgl-stb` too, by `prostor-sound`, which `prostor-engine` does without | BSD, 3 clauses |
| [imgui-java](https://github.com/SpaiR/imgui-java): `imgui-java-binding`, `imgui-java-natives-linux`, `imgui-java-natives-windows` | 1.92.7.1 | panels | `imgui`, `monitors` | MIT |
| [KTX-Software](https://github.com/KhronosGroup/KTX-Software), our build | 5.0.0-rc2 | images in blocks for the GPU | `import`, in `prostor-ktx-natives-linux` and `prostor-ktx-natives-windows` | Apache 2.0 and others: [`ktx/LICENCES.md`](ktx/LICENCES.md) |
| [Steam Audio](https://github.com/ValveSoftware/steam-audio), changed and built by us | 4.8.1 | a head for headphones, walls for sound | `prostor-acoustics`, which `prostor-engine` does without, in `prostor-acoustics-natives-linux` and `prostor-acoustics-natives-windows` | Apache 2.0 and others: [`acoustics/LICENCES.md`](acoustics/LICENCES.md) |
| [jsoniter-scala](https://github.com/plokhotnyuk/jsoniter-scala): `jsoniter-scala-core` | 2.45.0 | JSON | `gltf`, `scenefile`, `remote` | MIT |
| [KrightGameTools](https://github.com/Kright/KrightGameTools): `gametools-*` | 0.13.2 | geometry, matrices, arrays; by the author of Prostor | `model` and most others | MIT |
| [JTS Topology Suite](https://github.com/locationtech/jts): `jts-core` | 1.20.0 | polygons: union, cut, widening | `prostor-region`, and `prostor-osm` upon it, which `prostor-engine` does without | Eclipse Distribution License 1.0, which is BSD of 3 clauses; by choice, it is under the EPL 2.0 too |
| [ArrayView](https://github.com/Kright/ArrayView): `arrayview` | 0.4.2 | under KrightGameTools; by the author of Prostor | the same | MIT |
| [Scala](https://github.com/scala/scala3), its library: `scala-library`, `scala3-library` | 3.9.0 | the language | all | Apache 2.0 |

## Inside the native libraries
Read in their sources, at the commits they are built from.

| In | What | Licence |
|---|---|---|
| `lwjgl` | libffi; liburing, on Linux | MIT |
| `lwjgl-glfw` | GLFW, with mappings of gamepads from SDL; on Linux protocols of Wayland | zlib; MIT |
| `lwjgl-vma` | Vulkan Memory Allocator by AMD | MIT |
| `lwjgl-shaderc` | shaderc, SPIRV-Tools; SPIRV-Headers; glslang | Apache 2.0; MIT; BSD of 2 and 3 clauses, MIT and a permissive one of NVIDIA. Its parser is made by GNU Bison, which lets such a work go under any licence |
| `lwjgl-stb` | stb | MIT or public domain, by choice |
| `lwjgl-sdl` | SDL 3.4.14 | zlib |
| | in it hidapi, yuv2rgb, a header of OpenVR; protocols of Wayland, keys and settings of X; mathematics of Sun; miniz, dlmalloc | BSD of 3 clauses; MIT and its older words; permissive; public domain |
| `lwjgl-meshoptimizer` | meshoptimizer | MIT |
| `lwjgl-spvc`, `lwjgl-ktx` | Java alone, no natives of LWJGL's | |
| `imgui-java-natives-*` | Dear ImGui with its fonts ProggyClean and ProggyForever, ImPlot, imnodes, ImGuizmo, imgui-node-editor, ImGuiColorTextEdit, imgui-knobs, the memory editor of imgui_club | MIT |
| | FreeType, with zlib in it | the FreeType License, which wants a line of thanks in the documents of a product: it is in `NOTICES.txt`; zlib |
| | on Windows the runtimes of MinGW-w64 and GCC | permissive, file by file; GPL 3 with an exception that lets a program of any licence hold them |

## Data in the jars
| What | Where | Licence |
|---|---|---|
| Inter Medium 4.1, of which we keep 477 letters | `prostor-text`, its licence beside it | SIL OFL 1.1; it reserves no name, so the cut font keeps its own |
| JetBrains Mono NL SemiBold 2.304, unchanged | `prostor-imgui`, its licence beside it | SIL OFL 1.1 |
| the stars: the Henry Draper Catalogue, 1918–1924, by the copy of NASA | `prostor-stars`; [`stars/DESIGN.md`](stars/DESIGN.md) | public domain |
| the face of the moon: the camera of NASA's Lunar Reconnaissance Orbiter | the same | public domain |
| names of cities: "Populated Places" 5.1.2 of [Natural Earth](https://www.naturalearthdata.com/about/terms-of-use/), cut down | `prostor-osm`, which `prostor-engine` does without; [`osm/DESIGN.md`](osm/DESIGN.md) | public domain: "All versions of Natural Earth raster + vector map data found on this website are in the public domain", "No permission is needed to use Natural Earth"; its names in other languages, and where the cities lie, are of [Wikidata](https://www.wikidata.org/wiki/Wikidata:Licensing), CC0 |

**The head** in `prostor-acoustics-natives-*` is subject 124 of the CIPIC HRTF Database, free for any use with its notice. The University of California asks, as a courtesy and not as a term, that who develops a commercial product with it writes them so: the address is in `NOTICES.txt`.

## In the repository, and in no jar of the engine
- **The roadster** of [`examples/drift`](examples/drift/README.md): by the author of Prostor, MIT.
- **The pictures `city.jpg` and `city-above.jpg`** of `docs/pictures` are drawn from data of OpenStreetMap, © its contributors, ODbL 1.0, and of Terrain Tiles; the credit stands below each.
- **The demos to download**, by `tools/demos`, have a Java with them: modules of [Eclipse Temurin](https://adoptium.net), GPL 2 with the Classpath Exception, with their texts in `runtime/legal`; `README.txt` there names its version and where its source is.
- **The physics of the plane** in [`examples/islands`](examples/islands/README.md): those of Dragonfly, by the same author, MIT.
- **Three models of Khronos** for tests, CC0 1.0: `gltf/src/test/resources/khronos/README.md`.
- **A sound of tests**, `two-tones.ogg` of `sound/src/test/resources`: two tones made by numbers, MIT.
- **Pictures of tests**, `import/src/testkit/resources`: made by `make.py` beside them; `photograph.jpg`, `normals.jpg` and `normals-rough.jpg` are cut from asphalt_01 and asphalt_pit_lane of [Poly Haven](https://polyhaven.com/license), CC0. The colour profiles in two are those of Little CMS, "No copyright, use freely".
- **The pictures of `README.md`** are frames of Prostor, MIT.
- **`tools/models` fetches more** and git does not hold it; each has its licence in `tools/models.txt`. All are CC0 but four of Khronos under CC BY 4.0: who shows a picture of them names the author.
  NegativeScaleTest, NormalTangentMirrorTest and AlphaBlendModeTest are by Ed Mackey, Analytical Graphics, Inc.; OrientationTest is by Khronos.

## Formulas of others
Taken are formulas and numbers, which are free; the code is our own, and no notice is asked for. Papers are named where a formula stands, and in the `DESIGN.md` of `sky`, `tone`, `view`, `light` and `smoke`.
Nearest to code of others are a few lines each: the hash of the noises, three multipliers and the end of MurmurHash (`cloud_noise.glsl`, `smoke_noise.glsl`), and one like it with two (`grass_moved.glsl`), the hash PCG (`star_twinkle.glsl`), and the tables of BC7 out of the specification of the format, in a test.

## For tests and the build alone
A game gets none of these.

| Library | Version | What for | Licence |
|---|---|---|---|
| [ScalaTest](https://github.com/scalatest/scalatest): `scalatest*`, `scalactic` | 3.2.20 | tests | Apache 2.0 |
| [scala-xml](https://github.com/scala/scala-xml): `scala-xml` | 2.1.0 | under ScalaTest | Apache 2.0 |
| [jsoniter-scala](https://github.com/plokhotnyuk/jsoniter-scala), its macros: `jsoniter-scala-macros` | 2.45.0 | writes the readers of JSON as we compile | MIT |

The natives of `lwjgl-spvc`, SPIRV-Cross, serve tests alone: Apache 2.0. sbt is under Apache 2.0; its one plugin here, sbt-pgp, which signs a release, is under BSD of 3 clauses. The programs that `tools` calls, as docker, Xvfb, ffmpeg or fontTools, are those of your computer; nothing of them is handed on.

## How this is kept right
`ThirdPartySuite` compares both tables of libraries with what sbt resolves, and the versions with `NOTICES.txt`: a new library or another version fails it. KTX-Software and Steam Audio are ours to build and lie in git, so `PublishedModulesSuite` compares them with the tags in `tools/ktx-natives` and `tools/acoustics-natives`. Then, before the number is changed:
1. read the licence in the sources of that version, not in the pom alone;
2. for natives see what is compiled into them. LWJGL writes the commit into its jars, `META-INF/…/*.git`; imgui-java has submodules, and FreeType in `vendor`;
3. put the text or the changed year into `NOTICES.txt`, then the line here.
