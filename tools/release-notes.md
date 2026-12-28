**Prostor is a lightweight graphics engine over Vulkan 1.3 for games and apps with open worlds**, a library for Scala 3 on the JVM, for Windows and Linux. Pictures and all that it can do: [README](https://github.com/Kright/Prostor/blob/v@version@/README.md).

## To see it
The demos, ready to run: a plane over islands, a car in an old town, an island with woods. No Java and nothing else is to be installed; a card of NVIDIA or AMD with a driver of Vulkan 1.3 is needed, or a Steam Deck.

| | Take | Then |
|---|---|---|
| **Windows** | `prostor-demos-@version@-windows-x64.zip` | unpack all of it, a double click on `islands.bat` |
| **Linux, Steam Deck** | `prostor-demos-@version@-linux-x64.tar.xz` | `tar xf` with its name, `./islands.sh` in its folder |

`README.txt` inside tells the keys. Windows may warn of a file that nobody has signed: "More info", "Run anyway". The sums of the files are in `SHA256SUMS`.

## To make a game with it
Nothing is to be downloaded here: sbt takes the engine from Maven Central, with its native libraries. All of `build.sbt` is
```scala
@build.sbt@
```
The first program and what comes after it: [README](https://github.com/Kright/Prostor/blob/v@version@/README.md#the-first-program), [the guide](https://github.com/Kright/Prostor/blob/v@version@/docs/guide.md). "Source code" below is this repository at that version.

## What is new in 0.1.0
The first release.
