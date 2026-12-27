package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VK10.{VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BIT, VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT}

import scala.collection.immutable.ArraySeq

/** What a pipeline must know of the passes it draws in: it can be made before any image is.
 *
 * @param layers drawn at once, by multiview if more than one */
final case class VulkanTargetFormats(colors: ArraySeq[VulkanFormat],
                                     depth: VulkanFormat | Null = null,
                                     samples: Int = 1,
                                     layers: Int = 1) derives CanEqual {
  require(colors.nonEmpty || depth != null, "a pass that draws neither colour nor depth")
  require(!colors.exists(_.depth) && (depth == null || depth.depth), s"$this: a depth among colours, or a colour in place of the depth")
  require(Integer.bitCount(samples) == 1 && layers >= 1, s"$this: samples are 1, 2, 4 and so on, layers at least 1")

  /** throws if the device has no pass into them: a driver may die of a pipeline for one
   *
   * @param who for the message */
  private[vulkan] def requireOn(card: VulkanPhysicalDevice, who: String): Unit = {
    if (colors.length > card.maxPassColors || layers > card.maxPassLayers) {
      throw new VulkanException(s"$who: ${colors.length} colours of $layers layers, and $card draws into ${card.maxPassColors} of ${card.maxPassLayers} at most")
    }
    if ((card.passSamples & samples) == 0) {
      throw new VulkanException(s"$who: $samples samples, and $card draws with ${VulkanFormat.countsOf(card.passSamples).mkString(", ")}")
    }
    for (format <- colors ++ Option(depth)) {
      val target = if (format.depth) VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT else VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BIT
      if ((format.featuresOn(card) & target) == 0) throw new VulkanException(s"$who: $card does not draw into images of $format")
    }
  }

  override def toString: String = {
    val formats = colors ++ Option(depth)
    s"${formats.mkString(" + ")}, samples: $samples, layers: $layers"
  }
}


object VulkanTargetFormats {
  /** The number of [[glsl]] among the constants of specialization; a program has the others. */
  private[vulkan] inline val colorFormatConstant = 0

  /** `colorFormat` in a fragment shader: the `VkFormat` of the first colour it is made to write, [[VulkanFormat.vk]]; 0 in any other. A pipeline
   * is made for its formats, so an `if` by it costs nothing. */
  val glsl: String = s"layout(constant_id = $colorFormatConstant) const int colorFormat = 0;\n"
}
