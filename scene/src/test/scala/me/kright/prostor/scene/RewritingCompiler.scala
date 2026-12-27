package me.kright.prostor.scene

import me.kright.prostor.vulkan.{ShaderCompiler, VulkanShaderStage, VulkanSpirv}

/** Puts `into` in place of `from` in every text that has it: a shader without one of its effects. */
final class RewritingCompiler(compiler: ShaderCompiler, from: String, into: String) extends ShaderCompiler {
  var rewritten = 0

  override def compile(stage: VulkanShaderStage, source: String, name: String): VulkanSpirv = {
    if (source.contains(from)) rewritten += 1
    compiler.compile(stage, source.replace(from, into), name)
  }
}
