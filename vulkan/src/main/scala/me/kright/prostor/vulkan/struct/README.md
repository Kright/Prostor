# struct: data shared with shaders

A case class with `derives GpuStruct` is a structure of std430: its offsets, its text in GLSL and the code that writes it come from one
declaration. The example is compiled by `GpuStructReadmeSuite`:

```scala
final case class Lamp(place: Pga3dVector, radius: Float, colour: LinearRgb, shadow: GpuTexture) derives GpuStruct
final case class LampPush(lamps: GpuAddress[Lamp], visible: GpuOutput[Int], count: Int, pad: Pad[4] = Pad()) derives GpuStruct

val lamps = GpuArray[Lamp](mapped)                               // over a MemorySegment; GpuArray.allocate makes one
lamps.setAll(i => Lamp(places(i) - origin, radius = 5, colours(i), GpuHandle(i)))
lamps(3) = lamps(4)
val glsl = GpuStruct[LampPush].glsl                              // of several types: GlslStructs.text(GpuStruct[A], GpuStruct[B])
```
In the shader: `push.lamps.at[i].radius`, and `push.visible.at[i] = 1`. The kinds of fields are listed at `GpuStruct`.

## Rules
- **2–4 `Double` are a `vecN`**: any case class of them, in the order of its fields, narrowed when written. So `Exposure(ev, gain)` is a `vec2`
  too, aligned to 8. A single `Double` is refused: write `Float`.
- **A hole does not compile.** The message names the field and the bytes; reorder the fields or add `Pad[4]`, which writes zeros. An array of
  `vec3` or `ivec3` has a hole in every element.
- **A field named by a word of GLSL does not compile**: `half`, `sample`, `filter`, `buffer`, `smooth`, `input`.
- `GpuAddress[T]` is `readonly` in the shader, `GpuOutput[T]` is written. A structure may refer to itself by them, never hold itself.
- `GpuUntypedAddress` is for data whose type the holder does not know, `uvec2` in GLSL. Who knows the type declares the block and turns the address
  into it, `SkyAt(push.sky)`, under `GL_EXT_buffer_reference_uvec2`.
- `Mat4` takes a matrix of rows as pga3d has them. `Affine3x4` holds rows: `vec4(point, 1.0) * affine`.
- **A method that takes any `T` is `inline`, with `inline value: T`**, and calls `GpuStruct.write` or `writeAll`. There is no other writer.
- **`Lamp(place, 5f)` in the call of such a method makes no `Lamp`**: its arguments are evaluated in their order, all before the first byte is written, so
  `lamps(3) = Lamp(lamps(3).place, 7f, …)` is sound. Structures, vectors and paddings inside it are not made either. What cannot be left out is made as usual:
  a class with code in its body, a `require` for one, or with parents of its own, and what an `apply` of one's own returns. Points and vectors of pga3d
  are among these, for their `inline val w`.
- 16-bit numbers are not std430: indices need a buffer of their own kind.

## Traps
- **Passing the value as an ordinary parameter allocates it.** HotSpot does not always take away an object that is made and then taken apart: it stops inlining
  constructors after some 30 numbers written in one method, so `write` moves its code into a method of its own; and by the order in which it compiled a long frame
  a structure of a push stayed for good in 6 runs of 7, before it was left out.
- **SPIRV-Cross (LWJGL 3.4.3) kills the JVM** on a structure used both by value and behind an address, if it refers to a third one that refers
  to itself. shaderc compiles it, and the wrapper takes it: it does not ask SPIRV-Cross, the tests of layouts do.
- The segment must be native memory aligned to `kind.align`; a segment over an `Array[Byte]` is refused by the JVM.
- Two structures of one simple name cannot meet in one shader; the message gives both full names.

## Numbers
48-byte records, 100 000 a pass, Ryzen 5950X, Java 25, three runs of `GpuArrayBenchmark`: 6.3–6.4 ns a record, by hand 6.1–6.2, no
allocation. Into ordinary memory: **memory mapped from the card is not measured**. A shared `Arena` costs nothing (measured).

## How it is made
`GpuStruct` → `GpuStructMacros`, where the compiler enters → `GpuKinds` (a type of Scala into a `GpuKind`, refusals) → `GpuKind` (sizes and
offsets), `GpuHoles` → `WriteCode`, with `ConstructorCall`, and `ReadCode`, over `SegmentCode`. `GlslStructs` makes the text of the same `GpuKind`.
