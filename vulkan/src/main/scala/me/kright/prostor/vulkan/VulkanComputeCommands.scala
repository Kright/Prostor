package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VK10.{VK_PIPELINE_BIND_POINT_COMPUTE, vkCmdBindPipeline, vkCmdDispatch}

/** What is recorded between the barriers of a compute bracket. */
final class VulkanComputeCommands private[vulkan](list: VulkanCommandList) extends VulkanBracketCommands(list, VK_PIPELINE_BIND_POINT_COMPUTE) {
  def bind(program: VulkanProgram): Unit = {
    if (!program.isCompute) throw new IllegalArgumentException(s"${program.label} is ${program.shape}, it draws and does not compute")
    constants.bind(program)
    vkCmdBindPipeline(vk, VK_PIPELINE_BIND_POINT_COMPUTE, program.computePipeline)
  }

  /** in groups, whose size is in the shader */
  def dispatch(x: Int, y: Int, z: Int): Unit = {
    constants.requirePushed()
    val most = list.device.physical.maxDispatch
    inlineRequire(x >= 0 && y >= 0 && z >= 0 && x <= most.x && y <= most.y && z <= most.z) {
      s"the list \"${list.label}\": a dispatch of $x x $y x $z groups, and ${list.device} takes ${most.x} x ${most.y} x ${most.z} at most"
    }
    vkCmdDispatch(vk, x, y, z)
    list.record.dispatched()
  }
}
