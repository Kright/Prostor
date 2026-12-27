package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.struct.GpuStruct
import org.lwjgl.vulkan.VkCommandBuffer

import java.lang.foreign.MemorySegment

/** what dispatches and draws have in common: push constants
 *
 * @param bindPoint `VK_PIPELINE_BIND_POINT_…` */
abstract class VulkanBracketCommands private[vulkan](list: VulkanCommandList, bindPoint: Int) {
  private[vulkan] val constants = new VulkanPushConstants(list)

  /** for commands of one's own */
  val vk: VkCommandBuffer = list.vk

  /** for the program that is bound; the first push of a type into it compares the type with the shader */
  final inline def push[T](inline value: T)(using struct: GpuStruct[T]): Unit = {
    val memory = beginPush(struct)
    GpuStruct.write[T](value, memory, 0)
    commitPush(struct)
  }

  final def beginPush(struct: GpuStruct[?]): MemorySegment = constants.begin(struct)

  final def commitPush(struct: GpuStruct[?]): Unit = constants.commit(struct)

  /** the table stays bound for all programs */
  private[vulkan] def begin(): Unit = {
    constants.enterBracket()
    list.device.table.bind(vk, bindPoint)
  }

  private[vulkan] final def end(): Unit = constants.leaveBracket()
}
