# prostor-natives

How the native libraries of LWJGL come to a program: with the module that calls them, for Linux and Windows, so **a game does nothing for it**, and one made on Linux runs on Windows. Why it is so: `DESIGN.md`.
There are none for Windows on ARM.

A module that calls LWJGL, or a program that calls one more library of it, brings the library with its natives in its `build.sbt` and begins with this line, which `LwjglNativesSuite` runs:

```scala
LwjglNatives.load("lwjgl-stb", classOf[STBDXT])
```

- **LWJGL reaches memory through FFM**, and Java has nothing to warn of. A program that calls LWJGL itself before it makes anything of the engine, a `MemoryStack` for one, begins with
  `LwjglNatives.prepare()`. What `-Dorg.lwjgl.system.memoryBackend` names is left as it is.
- What does not load is a `NativesException` with the line for `build.sbt`.
- **libktx is our own build**, without a decoder of LWJGL's whose licence is not open: `prostor-ktx-natives-linux` and `-windows`, by `prostor-import`. Do not add the natives of `lwjgl-ktx` beside them.
  They are a part of the engine, in its version. The licences of what is inside are in the jars, `META-INF/licenses`: a program packed into one jar keeps them, or ships `NOTICES.txt`, which has all: `THIRD-PARTY.md`.
- **Smaller**: the other system is 8 MB, taken out where the program is packed, `Runtime / fullClasspath ~= (_.filterNot(_.data.getName.contains("natives-windows")))`.
- **Files of a program**: `new UserFolders("drive")` has `config` for settings, `~/.config/drive`, `state` for what cannot be made again and `cache` for what can; on Windows `%APPDATA%` and twice `%LOCALAPPDATA%`.
- **They are unpacked once into `~/.cache/prostor`**, `%LOCALAPPDATA%` on Windows, 18 MB for each set of libraries; an old folder may be deleted. `-Dorg.lwjgl.system.SharedLibraryExtractPath` names another one. Several programs may start at once.
