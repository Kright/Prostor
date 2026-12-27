package me.kright.prostor.vulkan

import scala.collection.immutable.ArraySeq

enum VulkanValidation derives CanEqual {
  /** no layer; messages of the driver are thrown all the same */
  case Off
  /** the rules of the API and the barriers */
  case Core
  /** [[Core]] and checks inside shaders: an address out of bounds is found. Slow */
  case GpuAssisted

  /** of the validation layer, by its names (VK_EXT_layer_settings) */
  def settings: ArraySeq[(String, Boolean)] = this match {
    case Off => ArraySeq.empty
    case Core => ArraySeq(
      ("validate_sync", true),
      ("syncval_shader_accesses_heuristic", true),
      // with the limit the layer falls silent about an id after 10 messages
      ("enable_message_limit", false),
    )
    case GpuAssisted => Core.settings :+ ("gpuav_enable", true)
  }
}
