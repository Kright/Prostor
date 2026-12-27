package me.kright.prostor.scene

import me.kright.prostor.vulkan.{ShaderCompiler, VulkanShaderStage, VulkanSpirv}

import java.util.concurrent.ConcurrentHashMap

/** Keeps every text that is compiled. */
final class RecordingCompiler(compiler: ShaderCompiler) extends ShaderCompiler {
  /** by the source, the name of it */
  val texts = new ConcurrentHashMap[String, String]()

  override def compile(stage: VulkanShaderStage, source: String, name: String): VulkanSpirv = {
    texts.put(source, name)
    compiler.compile(stage, source, name)
  }
}
