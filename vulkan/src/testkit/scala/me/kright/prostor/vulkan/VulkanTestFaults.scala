package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VKCapabilitiesDevice

import java.lang.foreign.{Arena, FunctionDescriptor, Linker, ValueLayout}
import java.lang.invoke.MethodHandles

/** puts a function that only returns `result` in place of one of Vulkan, for the errors no driver gives on demand */
object VulkanTestFaults {
  def failing[T](device: VulkanDevice, function: String, result: Int)(body: => T): T = {
    val pointer = classOf[VKCapabilitiesDevice].getField(function)
    pointer.setAccessible(true)
    val capabilities = device.vk.getCapabilities
    val real = pointer.getLong(capabilities)
    val arena = Arena.ofShared()
    try {
      // the arguments stay in the registers they came in
      val stub = Linker.nativeLinker().upcallStub(MethodHandles.constant(classOf[Int], result), FunctionDescriptor.of(ValueLayout.JAVA_INT), arena)
      pointer.setLong(capabilities, stub.address())
      body
    } finally {
      pointer.setLong(capabilities, real)
      arena.close()
    }
  }
}
