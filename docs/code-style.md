# Code style

For who changes the engine, a person or an agent. Read it before you design a call, and go through the list at the end before a commit; a first draft may be written in any way that works.
How to run and measure: `AGENTS.md`. Why the engine is as it is: `docs/decisions.md`.

**In one sentence**: a reader needs nothing but the signatures. Every class, name and comment tells what the rest of the code does not, and what a call costs is seen in its signature.

## Design
- **Few entities, each with one clear role.** A class, a method, a parameter pays for itself; what repeats becomes a helper class, wrappers over FFI among them. `T | Null` rather than a second implementation of a trait; a package rather than a module of two files; no alias for one call, no parameter "for later".
- **A set of X is an X.** One call for one thing and for many: an array of places, a list of displays with one in it, an `Environment` around another. No special case in the signature.
- **Invariants in the language, not in prose**: `val`, an exact type, an `enum`, a named parameter, a `require` that names the bounds. Of two forms of the same data keep the one with fewer invariants.
- **Honest cost.** No hidden copy, allocation, compilation or wait for the GPU. Low-level code works with the array it is given. A class named as the fast one is faster, or it goes.
- **Measured, not believed.** A claim of speed or memory has a number, with the machine and the date, from `tools/bench` or a benchmark beside the suites; it is compared with the code before it, in turns. If the number contradicts the idea, the idea goes, and stays in `DESIGN.md` in one line.
- **One source of truth.** Maths and utilities are those of [KrightGameTools](https://github.com/Kright/KrightGameTools): look there before you write a matrix, an angle, a search, a shape or a lock. One of ours beside it needs a measured reason and a test that compares the two.
  Before you use a type read its methods: the formula is mostly there.
- **Layers do not know each other.** A lower one gets plain inputs and never names what is above: the scene knows no car, `sky` no scene. `ModuleGraphSuite` holds the graph.
- **Bricks, not a framework.** What a class offers is decided by who may use it, not by the one program that asked. The recipe of one game stays in that game. The engine starts no threads, owns no loop, has no singleton that changes.
- **The simple way by default, the rare one beside it**: a factory lies with its class, a default value serves most.
- Composition, not inheritance. A trait is for a second implementation that exists.

## What is seen from outside
Ask of each `private`: which invariant does it keep?
- **What cannot change is public**, handles and ids above all: `val vk` of a wrapper lets a program do what we have not thought of. An array in a field is used as it is, without methods around it.
- Private are fields that change together, and steps of an algorithm that mean nothing alone.
- What is made for the module only lies in a package below it and is `private[scene]`; what a program holds, gives or gets is in the package of the module itself (`docs/architecture.md`).

## Names
- **What it is, not how it is used.** Data are nouns, `Placement`; who does something ends in -er, `ShadowCuller`. A truth begins with `is` or `has`. Whole words, no abbreviations but those of the field: `lod`, `glsl`.
- **No nested classes.** `SmokeSettings`, not `Smoke.Settings`: a class of its own file, one public class a file. Short common names, `State`, `Cache`, are for what is private.
- One word for one thing in all modules. Look how a neighbour calls it.
- **Units**: metres, radians, seconds, lux, candela, cd/m²; y up, z ahead, x to the left. Any other unit is in the name: `gpuNs`, `degreesUnder`. `Double` on the CPU, `Float` in what the GPU reads.
- Several arguments of one type are named in the call. What is made on the card has a label like a path, module and thing: errors and the panel of memory show it.

## Comments
Write what a signature cannot say: an order of calls, a thread, a unit, where a number comes from, why the plain way was not taken. Nothing that repeats the declaration. Before you write one, try a better name, type or text of a `require`.
The document of a class is short; derivations and tables go to `DESIGN.md`.

## Scala
- `-Yexplicit-nulls -Werror -language:strictEquality`: optional is `T | Null`, tested by `x != null`; what is compared derives `CanEqual`; each package has its `nullChecks`. Braces, not indentation.
- **Early return in a block**: `if (…) { write(…); return }`.
- `ArraySeq` for a sequence that does not change, `Array` in hot code, no `Seq(…)`, which is a linked list.
- **Bulk data lie flat**: a `FlatArray` of a type of pga3d, an `ArrayView2d`; a bare `Array[Double]` only where no type fits or a measurement says so. Vertices and indices are typed streams in native memory.
- Native memory through FFM, `MemorySegment` and `Arena`; no `Unsafe`, no `ByteBuffer` but where LWJGL asks.
- **What must be freed is `AutoCloseable` with `close()`**, by no other name. The maker closes; an owner of several has a `CloseableScope`.

## In a frame, on the card
- **A warm frame allocates nothing.** Loops by `while`, `FastRange` or `cfor`; no tuple, boxed number or string on the way. A suite named `…AllocationSuite` counts.
- **A structure of the GPU is a case class that `derives GpuStruct`**: offsets, writing and GLSL come from it. Holes do not compile: reorder the fields or write a `Pad`. What is read together lies together; a suite holds the size.
- A number that code and shaders share stands once, in Scala, and goes into the GLSL as a text.
- Before a pass a list says which buffers of the GPU it reads and writes (`vulkan/README.md`): validation does not find what is forgotten behind an address.
- All that depends on the viewer is chosen once a frame, for all displays, eyes, mirrors and shadows. Nothing from the screen alone, no noise, no history of frames.

**A new effect is done when** it has a switch or a number in the settings of its brick, that changes while the program runs; switched off it costs nothing and the picture is the same to the bit; a test says that switched on it changes something; a scene of `bench` shows it; its price is in the `README.md`.

## Tests
- The name states the condition and what must hold; no comments in the body. An `assert` that needs words has them as its text.
- Edges are tested by their price: one that costs nothing is supported and tested; one that would cost a root, a branch or a division in hot code is not: the promise is narrowed instead.
- A changed formula is compared with the old one bit by bit in a unit test, once, and not by pictures; that test is not kept.

## Documents
Which there are and how they are written: `AGENTS.md`, "Documents". Beside that:
- A listing of the kind `scala` in a `README.md` is code of a suite, line by line; suites check it, and that each name in backticks is in the sources.
- A new call that a game may want gets a line in `docs/wishes.md`, a new way to go wrong one in `docs/faults.md`.

## Not this, but this
What is broken most often. The second of each pair is a line of the engine; `ReadmeNamesSuite` holds it to the sources.

**The library has it.** Lines of sines, with a sign to get wrong in each, stood where one call does
```scala not so
val (cos, sin) = (Math.cos(angle / 2), Math.sin(angle / 2))
val rotor = Pga3dRotor(s = cos, xy = -along.z * sin, xz = along.y * sin, yz = -along.x * sin)
Placement(Pga3dTranslator.addVector(origin - rotor.sandwich(origin)).geometric(rotor))
```
```scala
def turned(angle: Double): Placement = Placement((to v from).normalizedByBulk.exp(angle / 2))
```
**A lock, too**, by `withLock` of its `util`:
```scala not so
lock.lock()
val result = try vkQueueWaitIdle(vk) finally lock.unlock()
```
```scala
val result = lock.withLock(vkQueueWaitIdle(vk))
```
**A value for the GPU is passed on `inline`**, or each call leaves an object:
```scala not so
def draw[T](render: VulkanRenderCommands)(push: T)(using GpuStruct[T]): Unit = {
```
```scala
inline def draw[T](render: VulkanRenderCommands)(inline push: T)(using GpuStruct[T]): Unit = {
```
**A resource goes into a scope where it is made**: the second constructor may throw.
```scala not so
val glare = new Glare(glsl)
val tone = new EyeTone(glsl, glare)
def close(): Unit = { tone.close(); glare.close() }
```
```scala
val glare: Glare = app.scope(new Glare(app.glsl))
val tone: EyeTone = app.scope(new EyeTone(app.glsl, glare))
```
**An error says what is right**, for the reader is often an agent that sees nothing else:
```scala not so
require(slices <= 48, "invalid slices")
```
```scala
require(slices >= 8 && slices <= 48, s"8 to 48 slices of smoke, not $slices")
```
**A test tells by its name what holds**:
```scala not so
test("adaptation") { // must not depend on the frame rate
```
```scala
test("a second later an eye is used to the same at 30 and at 240 frames a second, and at uneven ones") {
```

## Before a commit
1. Can a class, a method, a parameter or a comment go?
2. Is there a formula or a helper that KrightGameTools or a neighbour has?
3. Does each name say what the thing is, in whole words, with its unit if it is not the usual one?
4. Which invariant does each new `private` keep?
5. Does the frame allocate? Is all closed, also when a constructor throws?
6. Off: the same to the bit, at no cost? On: a test, a scene, a price?
7. Is what I say of speed measured?
8. Do the documents say what the code does now, and nothing twice?
9. Is in the diff only what was asked for?
10. `Run:` and `Not run:` in the message.
