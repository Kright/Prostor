# prostor-ktx-natives: an unofficial build of KTX-Software

**This is not a release of Khronos.** It is libktx of [KTX-Software](https://github.com/KhronosGroup/KTX-Software) by The Khronos Group, compiled for [Prostor](https://github.com/Kright/Prostor), a graphics engine that prepares images with it.
Faults of these jars are reported to Prostor, not to Khronos.

- **What is other than theirs**: the decoder of ETC by Ericsson is left out, for its licence is not open source. The code is not changed.
- **Made of** the tag `v5.0.0-rc2`, commit `16059fa93d834242a0aaed9bb54952d76b143fac`, by the script `tools/ktx-natives` in the repository of Prostor.
- **The version** is that of Prostor, whose part these jars are: the library is mostly the same from one to the next.
- **Two jars**, `prostor-ktx-natives-linux` and `prostor-ktx-natives-windows`, for x86-64, with a file each where the Java classes of `lwjgl-ktx` look for it, and the licences of all that is in it.

**There is no Java or Scala here**, so the jars of sources and of documentation hold only this page and `LICENCES.md`. What the compiler has read is listed in the jar with the library, `sources.txt` below `META-INF/licenses`, and the versions of the compilers in `compilers.txt`.
