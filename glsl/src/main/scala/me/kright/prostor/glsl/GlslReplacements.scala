package me.kright.prostor.glsl

import me.kright.prostor.vulkan.{ShaderCompiler, VulkanShaderStage, VulkanSpirv}

import scala.collection.immutable.ArraySeq

/** Texts that stand in place of pieces together, one for a name. */
private[glsl] final class GlslReplacements(val all: ArraySeq[GlslReplacement]) {
  GlslReplacement.requireOneForName(all)
  private val byName = all.map(replacement => replacement.name -> replacement).toMap

  def in(shader: GlslPiece): ArraySeq[GlslReplacement] = shader.pieces.flatMap(piece => byName.get(piece.name))

  def compile(compiler: ShaderCompiler, shader: GlslPiece, stage: VulkanShaderStage): VulkanSpirv = {
    try compiler.compile(stage, shader.source(piece => byName.getOrElse(piece.name, null)), shader.name) catch {
      case e: IllegalArgumentException if in(shader).nonEmpty => throw new IllegalArgumentException(explained(e.getMessage.nn, shader), e)
    }
  }

  /** An error in a piece of the engine is one of the program if what it asks for is not in the text of the program. */
  private def explained(message: String, shader: GlslPiece): String = {
    val missing = for (piece <- shader.pieces; replacement <- byName.get(piece.name).toSeq; declaration <- GlslContract.missing(piece.gives, replacement.text)) yield {
      s"${replacement.file}: error: there is no `$declaration`, which `${piece.name}` gives"
    }
    val isNamed = missing.nonEmpty || message.linesIterator.exists(line => in(shader).exists(replacement => line.startsWith(s"${replacement.file}:")))
    val place = if (isNamed) ArraySeq.empty[String] else ArraySeq(s"in ${shader.name}, where there is ${in(shader).mkString(", ")}")
    (missing ++ (message +: place)).mkString("\n")
  }
}
