package me.kright.prostor.vulkan

import org.lwjgl.system.{MemoryStack, Platform}
import org.lwjgl.vulkan.VK10.{VK_SUCCESS, vkCreateInstance, vkDestroyInstance}
import org.lwjgl.vulkan.VK13.VK_API_VERSION_1_3
import org.lwjgl.vulkan.{VkApplicationInfo, VkInstance, VkInstanceCreateInfo}

import java.nio.file.{Files, Path}
import java.util.concurrent.CountDownLatch
import scala.util.Using

/** Keeps the driver of NVIDIA loaded from before the first instance of the process until its exit, by an instance of its own. Unloaded with the last instance and loaded
 * again, it kills the process; and so it does when another thread closes the last instance than has made the first. So this one has a thread. See vulkan/DESIGN.md */
private[vulkan] final class VulkanDriverKeeper {
  private val isMade = new CountDownLatch(1)
  private val isOver = new CountDownLatch(1)

  private val thread = Thread.ofPlatform().daemon().name("vulkan/driver").start { () =>
    val instance = try make() finally isMade.countDown()
    if (instance != null) {
      isOver.await()
      vkDestroyInstance(instance, null)
    }
  }
  isMade.await()
  Runtime.getRuntime.addShutdownHook(new Thread(() => {
    isOver.countDown()
    thread.join()
  }))

  /** null where the loader makes none: the program's own tells why */
  private def make(): VkInstance | Null = Using.resource(MemoryStack.stackPush()) { stack =>
    val info = VkInstanceCreateInfo.calloc(stack).sType$Default()
      .pApplicationInfo(VkApplicationInfo.calloc(stack).sType$Default().apiVersion(VK_API_VERSION_1_3))
    val made = stack.mallocPointer(1)
    if (vkCreateInstance(info, null, made) == VK_SUCCESS) new VkInstance(made.get(0), info) else null
  }
}


private[vulkan] object VulkanDriverKeeper {
  private lazy val ofProcess = new VulkanDriverKeeper

  def keep(): Unit = if (Platform.get().eq(Platform.LINUX) && Files.exists(Path.of("/proc/driver/nvidia/version"))) ofProcess
}
