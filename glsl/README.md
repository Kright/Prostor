# prostor-glsl

GLSL into SPIR-V: `ShadercCompiler`, the `ShaderCompiler` of `prostor-vulkan`, by shaderc of LWJGL. The example is compiled and run by `ShadercReadmeSuite`:

```scala
final case class FillPush(values: GpuOutput[Int], first: Int, count: Int) derives GpuStruct

val glsl = scope(new ShadercCompiler)                            // one for the whole program
val text =
  s"""#version 460
     |${GpuStruct[FillPush].glsl}
     |layout(local_size_x = 64) in;
     |layout(push_constant) uniform Push { FillPush push; };
     |void main() {
     |  int i = int(gl_GlobalInvocationID.x);
     |  if (i < push.count) push.values.at[i] = push.first + i;
     |}""".stripMargin
val fill = scope(new VulkanProgram("numbers/fill", ArraySeq(glsl.compile(VulkanShaderStage.Compute, text, "fill.comp"))))
```

- **An error** is an `IllegalArgumentException` with a line for each error, `fill.comp:7: error: …`; `#line 1 "name"` names a part of the text, under
  `GL_GOOGLE_cpp_style_line_directive`. A warning is an error.
- **Any thread**, several at once by one compiler; its `close` waits for them, and a text after it is refused.
- **Keep one.** The first text of the first compiler takes 60 ms, a small one after it 0.5 ms: glslang builds its tables, and drops them when the last
  compiler closes (Ryzen 5950X).
- **Not optimized**: the optimizer takes away the names push constants are checked by, and took nine times as long for the 145 shaders of a car simulator. Drivers optimize themselves.
- **A field named by a word of GLSL** does not compile: `filter`, `sampler`, `sample`, `smooth`; `length` compiles and cannot be read.
- The tests of `prostor-vulkan` that need GLSL are here too, in the package of the wrapper.

## Shared GLSL
A shader is a `GlslPiece(name, structs, text, uses*)`, `piece.compile(compiler, stage)`: the text of what it uses stands before it, once. No `#version`, no folders of includes. More of it: `DESIGN.md`.

**A text of a program in place of a piece of the engine.** `new ReplacingCompiler(compiler, ArraySeq(GlslReplacement.read("lit", file)))`: whoever makes passes with it, of any module, gets the program's `lit` in every
shader that has the piece. `ProstorApp` has one already, its argument `shaders` (`engine/README.md`, 7).
- **The contract stands at the head of the text of each piece**: `// gives:` what others take from it, by names and types that have to stay, `// takes:` the pieces it calls. Numbers of its own: `DESIGN.md`.
- **To add to what the engine has**: `#define lit engineLit`, its text, `#undef lit`, then a `lit` that calls `engineLit`.
- Errors name the file of the program and its line.
- **A compiler of your own goes inside**, `new ReplacingCompiler(own, …)`: a wrapper around a `ReplacingCompiler` gets whole texts and no pieces, so nothing is replaced, and nobody says so.
```scala signatures
new GlslPiece(name, structs, text, uses: GlslPiece*)
GlslPiece.resource(beside, file): String                      // a text that lies beside a class
PackedBits(name, shift, count)                                // a number in some bits of an `Int` of a record: `bits(number)`, `bits.of(word)`, in GLSL `bits.glsl(word)`
piece.compile(compiler, stage): VulkanSpirv
new GlslReplacement(name, text, file); GlslReplacement.read(name, file): GlslReplacement
new ReplacingCompiler(compiler, first)
replacing.names: ArraySeq[String]                             // of all pieces it has compiled by now
replacing.unused: ArraySeq[GlslReplacement]                   // whose name no shader has had: it is wrong, or what has the piece is not made yet
replacing.change(replacements): ShaderChange                  // other texts while frames go on, on any thread, as long as compiling takes; a wrong one throws and nothing has changed
change.take()                                                 // between two frames: from here on all is drawn with them; `close()` if it is not taken
replacing.isBehind                                            // a program was in the making meanwhile and has the texts of before: change once more
```

## A pass over a whole picture
A fragment shader for every pixel, by one triangle. It lies infinitely far, so by the default state it is behind all that stands there; over all of it: `depthCompare = VulkanCompare.Always`.
```scala signatures
new CoveringProgram(label, fragment, compiler, state = VulkanPipelineState())
covering.prepare(targets)                                     // makes its pipeline, on any thread, before the first frame
covering.draw(render)(push)                                   // inside `list.render`
```
An example is in `tone/README.md`.
