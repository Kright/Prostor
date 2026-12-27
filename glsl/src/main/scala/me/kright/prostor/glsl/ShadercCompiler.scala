package me.kright.prostor.glsl

import me.kright.gametools.util.withLock
import me.kright.prostor.natives.LwjglNatives
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanShaderStage, VulkanSpirv}
import org.lwjgl.system.MemoryStack
import org.lwjgl.util.shaderc.Shaderc
import org.lwjgl.system.MemoryUtil.{NULL, memFree, memUTF8}
import org.lwjgl.util.shaderc.Shaderc.*

import java.lang.foreign.{Arena, MemorySegment}
import java.util.concurrent.locks.ReentrantReadWriteLock
import scala.util.Using

/** GLSL into SPIR-V by shaderc; a warning is an error. One for a program: the first text of the first compiler takes 60 ms, for glslang
 * builds its tables, and it drops them with the last compiler. Not optimized: the optimizer takes away the names push constants are
 * checked by. */
final class ShadercCompiler extends ShaderCompiler, AutoCloseable {
  LwjglNatives.load("lwjgl-shaderc", classOf[Shaderc])
  private val compiler = ShadercCompiler.requireMade(shaderc_compiler_initialize())
  private val options = ShadercCompiler.requireMade(shaderc_compile_options_initialize())
  shaderc_compile_options_set_target_env(options, shaderc_target_env_vulkan, shaderc_env_version_vulkan_1_3)
  shaderc_compile_options_set_warnings_as_errors(options)

  // shaderc allows calls with one compiler from many threads, and a call with a closed one kills the JVM: calls share the lock, `close` does not
  private val lock = new ReentrantReadWriteLock
  private var isClosed = false

  override def compile(stage: VulkanShaderStage, source: String, name: String): VulkanSpirv = lock.readLock.withLock {
    if (isClosed) throw new IllegalStateException(s"$name: the compiler of shaders is closed")
    compileNow(stage, source, name)
  }

  /** waits for the texts that are compiled now */
  override def close(): Unit = lock.writeLock.withLock {
    if (!isClosed) {
      isClosed = true
      shaderc_compile_options_release(options)
      shaderc_compiler_release(compiler)
    }
  }

  private def compileNow(stage: VulkanShaderStage, source: String, name: String): VulkanSpirv = {
    val result = ShadercCompiler.requireMade(start(stage, source, name))
    try {
      if (shaderc_result_get_compilation_status(result) != shaderc_compilation_status_success) {
        throw new IllegalArgumentException(String.valueOf(shaderc_result_get_error_message(result)).stripTrailing)
      }
      val words = MemorySegment.ofBuffer(shaderc_result_get_bytes(result))
      new VulkanSpirv(stage, name, Arena.ofAuto().allocate(words.byteSize, 4).copyFrom(words))
    } finally shaderc_result_release(result)
  }

  private def start(stage: VulkanShaderStage, source: String, name: String): Long = {
    val kind = stage match {
      case VulkanShaderStage.Vertex => shaderc_vertex_shader
      case VulkanShaderStage.Fragment => shaderc_fragment_shader
      case VulkanShaderStage.Compute => shaderc_compute_shader
    }
    // the stack of LWJGL is too small for the text of a large shader
    val text = memUTF8(source, false)
    try Using.resource(MemoryStack.stackPush()) { stack =>
      shaderc_compile_into_spv(compiler, text, kind, stack.UTF8(name), stack.UTF8("main"), options)
    } finally memFree(text)
  }
}


object ShadercCompiler {
  private def requireMade(handle: Long): Long = {
    if (handle == NULL) throw new IllegalStateException("shaderc has no memory")
    handle
  }
}
