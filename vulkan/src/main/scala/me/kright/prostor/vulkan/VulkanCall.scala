package me.kright.prostor.vulkan

import org.lwjgl.system.{CustomBuffer, MemoryStack}
import org.lwjgl.vulkan.EXTDebugReport.VK_ERROR_VALIDATION_FAILED_EXT
import org.lwjgl.vulkan.KHRSurface.{VK_ERROR_NATIVE_WINDOW_IN_USE_KHR, VK_ERROR_SURFACE_LOST_KHR}
import org.lwjgl.vulkan.KHRSwapchain.{VK_ERROR_OUT_OF_DATE_KHR, VK_SUBOPTIMAL_KHR}
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK11.{VK_ERROR_INVALID_EXTERNAL_HANDLE, VK_ERROR_OUT_OF_POOL_MEMORY}
import org.lwjgl.vulkan.VK12.{VK_ERROR_FRAGMENTATION, VK_ERROR_INVALID_OPAQUE_CAPTURE_ADDRESS}

import java.nio.{IntBuffer, LongBuffer}
import scala.collection.immutable.ArraySeq
import scala.reflect.ClassTag
import scala.util.Using

/** the ways a function of Vulkan is called again and again */
object VulkanCall {
  def check(result: Int, function: String): Unit = {
    if (result != VK_SUCCESS) throw new VulkanException(s"$function: ${resultName(result)}", result = result)
  }

  /** the structs of the call go on the stack it is given */
  inline def handle(function: String)(inline make: (MemoryStack, LongBuffer) => Int): Long = {
    Using.resource(MemoryStack.stackPush()) { stack =>
      val made = stack.mallocLong(1)
      check(make(stack, made), function)
      made.get(0)
    }
  }

  /** @param ask called with null for the count, then with the buffer; again if the list has grown in between */
  def list[B <: CustomBuffer[B], T: ClassTag](function: String, allocate: Int => B)(ask: (IntBuffer, B | Null) => Int)(read: (B, Int) => T): ArraySeq[T] = {
    Using.resource(MemoryStack.stackPush()) { stack =>
      val count = stack.mallocInt(1)
      var found: ArraySeq[T] | Null = null
      while (found == null) {
        check(ask(count, null), function)
        // not on the stack: the extensions of a driver do not fit there
        val buffer = allocate(count.get(0))
        try {
          val result = ask(count, buffer)
          if (result != VK_INCOMPLETE) {
            check(result, function)
            found = ArraySeq.tabulate(count.get(0))(read(buffer, _))
          }
        } finally buffer.free()
      }
      found
    }
  }

  def resultName(result: Int): String = result match {
    case VK_NOT_READY => "VK_NOT_READY"
    case VK_TIMEOUT => "VK_TIMEOUT"
    case VK_INCOMPLETE => "VK_INCOMPLETE"
    case VK_SUBOPTIMAL_KHR => "VK_SUBOPTIMAL_KHR"
    case VK_ERROR_OUT_OF_HOST_MEMORY => "VK_ERROR_OUT_OF_HOST_MEMORY"
    case VK_ERROR_OUT_OF_DEVICE_MEMORY => "VK_ERROR_OUT_OF_DEVICE_MEMORY"
    case VK_ERROR_INITIALIZATION_FAILED => "VK_ERROR_INITIALIZATION_FAILED"
    case VK_ERROR_DEVICE_LOST => "VK_ERROR_DEVICE_LOST"
    case VK_ERROR_MEMORY_MAP_FAILED => "VK_ERROR_MEMORY_MAP_FAILED"
    case VK_ERROR_LAYER_NOT_PRESENT => "VK_ERROR_LAYER_NOT_PRESENT"
    case VK_ERROR_EXTENSION_NOT_PRESENT => "VK_ERROR_EXTENSION_NOT_PRESENT"
    case VK_ERROR_FEATURE_NOT_PRESENT => "VK_ERROR_FEATURE_NOT_PRESENT"
    case VK_ERROR_INCOMPATIBLE_DRIVER => "VK_ERROR_INCOMPATIBLE_DRIVER"
    case VK_ERROR_TOO_MANY_OBJECTS => "VK_ERROR_TOO_MANY_OBJECTS"
    case VK_ERROR_FORMAT_NOT_SUPPORTED => "VK_ERROR_FORMAT_NOT_SUPPORTED"
    case VK_ERROR_FRAGMENTED_POOL => "VK_ERROR_FRAGMENTED_POOL"
    case VK_ERROR_UNKNOWN => "VK_ERROR_UNKNOWN"
    case VK_ERROR_OUT_OF_POOL_MEMORY => "VK_ERROR_OUT_OF_POOL_MEMORY"
    case VK_ERROR_INVALID_EXTERNAL_HANDLE => "VK_ERROR_INVALID_EXTERNAL_HANDLE"
    case VK_ERROR_FRAGMENTATION => "VK_ERROR_FRAGMENTATION"
    case VK_ERROR_INVALID_OPAQUE_CAPTURE_ADDRESS => "VK_ERROR_INVALID_OPAQUE_CAPTURE_ADDRESS"
    case VK_ERROR_SURFACE_LOST_KHR => "VK_ERROR_SURFACE_LOST_KHR"
    case VK_ERROR_NATIVE_WINDOW_IN_USE_KHR => "VK_ERROR_NATIVE_WINDOW_IN_USE_KHR"
    case VK_ERROR_OUT_OF_DATE_KHR => "VK_ERROR_OUT_OF_DATE_KHR"
    case VK_ERROR_VALIDATION_FAILED_EXT => "VK_ERROR_VALIDATION_FAILED_EXT"
    case _ => s"VkResult $result"
  }
}
