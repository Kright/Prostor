package me.kright.prostor.view

import me.kright.prostor.vulkan.{ShaderCompiler, VulkanDevice}

/** An environment that is made before there is a device. An [[EnvironmentStack]] opens it, before shaders are compiled with its GLSL, and closes it; after that it
 * may be opened again. */
trait OpenableEnvironment extends Environment, AutoCloseable {
  /** Those [[below]] are open by now, and are not its to open. If it throws, it is as it was.
   *
   * @param top the uppermost of the stack: what passes of this one are seen through */
  def open(compiler: ShaderCompiler, top: Environment)(using VulkanDevice): Unit
}
