package me.kright.prostor.vulkan

/** Text into SPIR-V 1.6 for Vulkan 1.3; any thread. */
trait ShaderCompiler {
  /** Throws an `IllegalArgumentException` with a line for each error, `cull.comp:12: error: …`.
   *
   * @param source all of the text, there are no includes; `#line 1 "name"` names a part of it
   * @param name   what errors call the text where no `#line` does */
  def compile(stage: VulkanShaderStage, source: String, name: String): VulkanSpirv
}
