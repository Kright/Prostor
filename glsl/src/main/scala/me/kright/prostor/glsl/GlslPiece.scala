package me.kright.prostor.glsl

import me.kright.prostor.vulkan.struct.{GlslStructs, GpuStruct}
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanShaderStage, VulkanSpirv}

import java.nio.charset.StandardCharsets
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.util.Using

/**
 * A text of GLSL with the structures and the other pieces it stands on. There is no `#include`: a shader is a piece as well, whose text
 * has `main`, and [[source]] is all a compiler needs.
 *
 * @param name what errors of the compiler call this text, `dots:3: error`, and what a [[GlslReplacement]] calls the piece; one for each piece
 *             of a shader
 * @param text begins with the `#extension` lines it needs itself; those of addresses are switched on for all. What others take from it is
 *             told at its head: see [[gives]]
 */
final class GlslPiece(val name: String, val structs: ArraySeq[GpuStruct[?]], val text: String, val uses: GlslPiece*) {
  def source: String = source(_ => null)

  /** @param instead null leaves a piece as it is */
  def source(instead: GlslPiece => GlslReplacement | Null): String = {
    val structures = GlslStructs.text(pieces.flatMap(_.structs)*)
    val texts = pieces.map { piece =>
      val replacement = instead(piece)
      if (replacement == null) GlslPiece.numbered(piece.name, piece.text) else GlslPiece.closed(replacement)
    }
    GlslPiece.header + (GlslPiece.numbered("structs", structures) +: texts).mkString
  }

  def compile(compiler: ShaderCompiler, stage: VulkanShaderStage): VulkanSpirv = compiler match {
    case replacing: ReplacingCompiler => replacing.compile(this, stage)
    case _ => compiler.compile(stage, source, name)
  }

  /** What another text in place of this one has to have: the declarations in the lines `// gives: struct Lit; Lit lit(Surface s, SurfacePoint at)` of the
   * text. */
  def gives: ArraySeq[String] = GlslContract.of(text)

  /** all that [[source]] is put together from, this one the last: each once, after those it uses */
  lazy val pieces: ArraySeq[GlslPiece] = allPieces

  /** modules that do not know each other may each have made a piece of one text that stands on nothing, the table for one */
  private def isAlike(other: GlslPiece): Boolean = {
    (this eq other) || (text == other.text && Seq(this, other).forall(piece => piece.structs.isEmpty && piece.uses.isEmpty))
  }

  private def allPieces: ArraySeq[GlslPiece] = {
    val pieces = mutable.LinkedHashMap[String, GlslPiece]()

    def add(piece: GlslPiece): Unit = {
      piece.uses.foreach(add)
      require(pieces.getOrElseUpdate(piece.name, piece).isAlike(piece), s"two pieces of GLSL are named ${piece.name}, both are used by $name")
    }

    add(this)
    pieces.values.to(ArraySeq)
  }
}


object GlslPiece {
  /** a text in the resources of the package of `beside` */
  def resource(beside: Class[?], file: String): String = {
    val stream = beside.getResourceAsStream(file)
    if (stream == null) throw new IllegalArgumentException(s"no $file among the resources beside ${beside.getName}")
    Using.resource(stream)(in => new String(in.readAllBytes(), StandardCharsets.UTF_8))
  }

  private val header =
    """#version 460
      |#extension GL_GOOGLE_cpp_style_line_directive : require
      |#extension GL_EXT_buffer_reference : require
      |#extension GL_EXT_buffer_reference_uvec2 : require
      |""".stripMargin

  private def numbered(name: String, text: String): String = s"#line 1 \"$name\"\n$text\n"

  /** A bracket left open is an error at the function after it, which would be one of the engine. */
  private def closed(replacement: GlslReplacement): String = {
    val name = "endOf" + replacement.name.split("\\W|_").map(_.capitalize).mkString
    numbered(replacement.file, s"${replacement.text.stripTrailing}\nvoid $name() {}")
  }
}
