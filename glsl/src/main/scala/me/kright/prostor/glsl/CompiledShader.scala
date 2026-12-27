package me.kright.prostor.glsl

import me.kright.prostor.vulkan.VulkanShaderStage

import scala.collection.immutable.ArraySeq

/** what a stage of a program was compiled from */
private[glsl] final class CompiledShader(val shader: GlslPiece, val stage: VulkanShaderStage, replacements: ArraySeq[GlslReplacement]) {
  /** whether `others` make another text of it */
  def isOtherWith(others: GlslReplacements): Boolean = {
    val now = others.in(shader)
    now.map(_.name) != replacements.map(_.name) || now.map(_.text) != replacements.map(_.text)
  }
}
