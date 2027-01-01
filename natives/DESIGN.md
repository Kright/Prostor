# prostor-natives: why it is so

For who changes the module; how to use it is in `README.md`.

- **A module brings the natives that it calls**, for Linux and Windows, as dependencies: this one those of `lwjgl`, `prostor-vulkan` those of `lwjgl-vma`, `prostor-glsl`, `prostor-glfw`, `prostor-import`,
  `prostor-text` and `prostor-imgui` their own. LWJGL leaves this to the program by custom, seven lines with a version that has to fit; here the versions fit by themselves and the game of an author on Linux runs on
  Windows. The price is 8 MB of the other system. Who does not want them takes them out where the program is packed: `Runtime / fullClasspath ~= (_.filterNot(_.data.getName.contains("natives-windows")))`.
  Rejected: a module of its own that brings all, for it is one more line to forget, and who takes the wrapper alone would get shaderc and GLFW.
- **libktx is of our own build**: that of LWJGL holds a decoder of ETC by Ericsson, whose licence is not open source and names OpenGL, OpenGL ES and WebGL alone. We never called it, but a game would hand it on.
  - `tools/ktx-natives` compiles the source that LWJGL 3.4.3 takes, by its commit, with its options and `LIBKTX_FEATURE_ETC_UNPACK=OFF`, in containers named by their digests. The file of the decoder is not even fetched.
    Linux in the image that LWJGL builds in: glibc 2.27 and `GLIBCXX_3.4.22`, as theirs. Windows by MinGW, for theirs wants Visual Studio: its runtime is linked in, so the file needs only the UCRT, which is a part of Windows 10.
    A second build gives the same bytes; the packages of the compilers are not pinned, and `compilers.txt` in the jar tells which they were.
  - **BC7 is that of LWJGL's to the bit**, on Linux and on Windows 11: 18 images, colours, normals, surfaces, a cut-out and noise (2026-12-26). The time is the same, 4.1 s for all of them on the PC with either.
  - **The jars are two modules without code**, `ktx/linux` and `ktx/windows`: `prostor-ktx-natives-linux` and `-windows`, 2.5 and 2.8 MB, 5.4 and 6.3 unpacked. They go out with the engine in its version, so there is no release of their own to make first and no pair of versions to fit.
    Their pom, and a page in their jars of sources and documentation, say that this is no release of Khronos: `ktx/README.md`.
    `prostor-import` depends on both and on `lwjgl-ktx` for its Java classes alone. The library lies where LWJGL looks for it, the licences of all that is in it in `META-INF/licenses/<artifact>`, beginning with the list, `ktx/LICENCES.md`:
    it is made by hand from `sources.txt`, all files that the compiler has read, so a new version of libktx wants both compared.
  - **The built libraries lie in git**, 5.3 MB of its history for ever with each new build. Else every checkout and every contributor would need docker for a version of the engine; and what is published is to the bit what was tested, by the sums in `KtxNativesSuite`.
    They change only with libktx or with our way to build it: `tools/ktx-natives` writes them anew, and `KtxNatives.build` gets a new number.
  - `lwjgl-ktx` has the hashes of LWJGL's libraries beside its Java classes, and to another library LWJGL prints `Incompatible Java and native library versions`. `LwjglNatives.load` switches that check off while ours is loaded.
    A `.sha1` in our jar would not help, for the one beside the classes is the one believed, and in a program packed into one jar the two would be at one path. Now no path is in two jars.
  - An old libktx in the caches is not taken for the new one: the folder has another name, by `KtxNatives.build`, and where it has not, in a program of one jar, the bytes are compared and it is unpacked again.
- **What does not load is a `NativesException`** with the line for `build.sbt`. LWJGL says `Failed to locate library: liblwjgl.so`, and whoever asked first was blamed: once the driver of Vulkan.
- **LWJGL reaches memory through FFM** (decision 11a): by itself it takes `sun.misc.Unsafe`, and Java 25 warns of that in four lines. It chooses once, with its first `MemoryStack`, struct or library, so
  `LwjglNatives.prepare` stands before the first of them. A jar without its classes for Java 25, repacked without `Multi-Release: true`, has only `Unsafe` and is left with it.
  It costs nothing that is seen: `islands` on the quiet Steam Deck takes 4.46 ms of the processor a frame with either, 3 runs in turns that differ by 0.07; on the RTX 4080, beside five other programs,
  medians of 60 turns of three scenes went from −1 to +6 % (2026-12-25). Nor does the start of a program.
- **`UserFolders(program)`** knows the folders of the user, for settings, caches and what cannot be made again. It is here for this is the lowest module, and the natives go into the caches. A game gives its own name, or its
  settings lie beside those of others, where one file name means one file. `UserFolders.ofEngine` is `prostor`, common to all programs: natives and prepared models are the same for each.
- **They are unpacked into the caches of the user**, `~/.cache/prostor/lwjgl-…`, not into the common temporary folder, where another user of the machine could put theirs before. A program that has
  named a folder by `-Dorg.lwjgl.system.SharedLibraryExtractPath` or `…ExtractDirectory` keeps it. After the first class of LWJGL with natives it is too late, and each struct is one.
- **We unpack, not LWJGL** (`UnpackedLibrary`: aside, then one move). Its `SharedLibraryLoader` tries a folder by writing an empty file under the name of the library, and copies the library in under that name; another process
  that starts meanwhile loads half of it and dies of SIGBUS, or the file goes from under it, and it takes `lwjgl_<user>` in the common temporary folder. Of 80 starts, 16 at once with an empty folder, 17 died and 22 went there. Now it finds each library whole, by its
  CRC, and writes none. ImGui and Steam Audio are unpacked by the same code: on Windows, where a library that runs keeps its name, the slower of two programs failed at its move (by the code, not seen).
  - Where a library is there already LWJGL tries the folder by a file `.lwjgl.test`, one name for all: who deletes it second goes to the temporary folder, 10 of 160 starts. So its core is loaded under a lock of the file system, which dies with its process;
    a folder without locks, or a lock held for 3 s, is passed over, and then only that is left. With both, 696 starts by 12 and by 16 had no fault.
  - A program that names `…ExtractDirectory` has LWJGL's own way, with its fault.
- **A folder is shared only by programs that bring the same natives**: its name ends with a number made of the names of their jars, where `KtxNatives.build` stands for the version in ours, or each snapshot of the engine would leave a folder. LWJGL loads what lies in its folder though the class path has it not, so
  with one folder for all, what an author forgot was found on their machine, where another program had left it, and not on the player's. 18 MB a folder; an old one may be deleted.
