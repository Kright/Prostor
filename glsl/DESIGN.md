# prostor-glsl: how it is made

## Shared GLSL
`final class GlslPiece(name, structs: ArraySeq[GpuStruct[?]], text, uses: GlslPiece*)`. `piece.source` is the text for the compiler: `#version` and extensions, the
structures of all pieces by one call of `GlslStructs.text`, then every piece once, those it uses first, each under its own `#line`, so an error names the piece and
its line. `piece.compile(compiler, stage)` makes SPIR-V of it. No `#include`, no search paths. Long texts lie as `.glsl` files in resources. Two pieces of one name
do not meet in one shader, but for the same text that stands on nothing: a scene and a sky may each bring the table of the device. The extensions of addresses are always on; any other is switched on by the text that needs it, at its beginning: shaderc allows that after
other texts.

**A text of a program in place of a piece.** `new ReplacingCompiler(compiler, ArraySeq(GlslReplacement.read("lit", file)))` is a `ShaderCompiler`: whoever makes
passes with it, of any module, gets the program's `lit` in every shader and every variant that has the piece. With no replacements it gives the text that was. `ProstorApp`
has one already (`engine/README.md`, 7).
- **The contract stands at the head of the text of each piece**: `// gives:` what others take from it, `// takes:` the pieces whose functions it calls itself. The new text has to give the
  same, by the same names and types, and may call whatever stands before it: what those pieces give, and the structures of the piece. It cannot add a structure or a piece to
  them: for numbers of its own it declares a `buffer_reference` and reads it at the address of a buffer written into the text as two numbers (`SceneReplacementsSuite`).
- **Errors** name the file of the program and its line, `shaders/lit.glsl:7: error: …`; what is missing is told by its declaration, `there is no Lit lit(Surface s,
  SurfacePoint at), which lit gives`; an error seen only in a text of the engine says which text of the program is in that shader. Two texts for one name are refused.
  `unused` are the replacements whose name no shader has had by now.
- **Other texts while a program runs**: `change(replacements)`, on any thread, compiles all stages on the device that they make otherwise and the pipelines of their programs, or throws and
  nothing has changed; `take()` of the `ShaderChange` between two frames puts them in place. The compiler finds the programs by the SPIR-V it has made, so nobody registers a program. One that another
  thread was making meanwhile is told by `isBehind`: change once more. A program whose tables are kept over frames looks whether its `stages` are other ones, as the sky does.
- A shader is replaced as a piece is, `tone.frag` for one: it takes the same push. It may leave it unread.
- Rejected: the program names the pieces its text uses: more to write, and what stood before was enough for each case tried. The declarations checked before the
  compiler: a function may come out of a macro. A preprocessor and folders that are searched: one text in one place needs neither.
