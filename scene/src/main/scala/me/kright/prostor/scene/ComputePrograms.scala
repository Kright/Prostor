package me.kright.prostor.scene

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanDevice, VulkanProgram, VulkanShaderStage}

import scala.collection.immutable.ArraySeq

extension (compiler: ShaderCompiler) {
  /** @param shader a whole one, with its `main` */
  private[prostor] def computeProgram(label: String, shader: GlslPiece)(using VulkanDevice): VulkanProgram = {
    new VulkanProgram(label, ArraySeq(shader.compile(compiler, VulkanShaderStage.Compute)))
  }
}
