package me.kright.prostor.scene

import me.kright.prostor.vulkan.{ShaderCompiler, VulkanShaderStage, VulkanSpirv}

import java.util.concurrent.atomic.AtomicLong

/** Every shader gets a number that none had before, so a driver compiles it anew. */
final class FreshCompiler(compiler: ShaderCompiler) extends ShaderCompiler {
  val spentNs = new AtomicLong
  private val fresh = 1 + System.nanoTime() % 1_000_000 / 1e9

  override def compile(stage: VulkanShaderStage, source: String, name: String): VulkanSpirv = {
    val begun = System.nanoTime()
    val changed = source.replace("gl_Position = ", s"gl_Position = $fresh * ").replace("/ change + 0.5", s"/ change + 0.5 * $fresh")
      .replace("brdfPi = 3.14159265", s"brdfPi = $fresh * 3.14159265").replace("vec2(owned) + 0.5", s"vec2(owned) + 0.5 * $fresh")
    require(changed != source, name)
    val result = compiler.compile(stage, changed, name)
    spentNs.addAndGet(System.nanoTime() - begun)
    result
  }
}
