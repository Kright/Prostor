package me.kright.prostor.scene.pipeline

import me.kright.prostor.vulkan.VulkanProgram

/** A program whose shaders nobody has compiled before [[made]] is asked for the first time, on any thread; another that asks meanwhile waits. After a mistake in a text it may be asked again. */
private[scene] final class WantedProgram(make: () => VulkanProgram) {
  lazy val made: VulkanProgram = make()
}
