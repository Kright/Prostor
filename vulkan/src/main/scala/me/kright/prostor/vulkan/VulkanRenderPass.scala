package me.kright.prostor.vulkan

import scala.collection.immutable.ArraySeq

/** Which images are drawn into and what becomes of them. Made once and used by any list: it holds no object of Vulkan and is not
 * closed. All its attachments are of one size, of as many layers and samples; more layers than one are drawn at once, and a shader tells them
 * by `gl_ViewIndex`. */
final class VulkanRenderPass(val label: String, val colors: ArraySeq[VulkanAttachment], val depth: VulkanAttachment | Null = null) {
  private val attachments = colors ++ Option(depth)
  require(attachments.nonEmpty, s"the pass \"$label\" has nothing to draw into")

  private val first = attachments.head.view
  val width: Int = first.width
  val height: Int = first.height

  /** all that it writes: attachments and what they are resolved into */
  val views: ArraySeq[VulkanImageView] = attachments.map(_.view) ++ attachments.flatMap(attachment => Option(attachment.resolve)).map(_.to)

  views.foreach(requireTarget)
  colors.foreach(requireColor)
  if (depth != null) requireDepth(depth)
  attachments.foreach(requireSamples)
  for (i <- views.indices; other <- views.drop(i + 1)) require(!views(i).overlaps(other), s"the pass \"$label\" writes twice into ${views(i)}")

  val targets: VulkanTargetFormats =
    VulkanTargetFormats(colors.map(_.view.format), if (depth == null) null else depth.view.format, first.image.info.samples, first.layerCount)
  targets.requireOn(first.image.device.physical, s"the pass \"$label\"")

  /** what it writes of `view`; null for nothing */
  private[vulkan] def writtenPartOf(view: VulkanImageView): VulkanImageView | Null = {
    var i = 0
    while (i < views.length) {
      if (views(i).overlaps(view)) return views(i)
      i += 1
    }
    null
  }

  private def requireTarget(view: VulkanImageView): Unit = {
    require(view.image.info.target, s"the pass \"$label\" draws into $view, which was made without `target = true`")
    require(view.mipCount == 1, s"the pass \"$label\" draws into $view of ${view.mipCount} mips: it takes one, `view(mips = 0 to 0)`")
    require(view.width == width && view.height == height && view.layerCount == first.layerCount,
      s"the pass \"$label\" draws into $first of ${sizeOf(first)} and into $view of ${sizeOf(view)}: their sizes and layers must be equal")
  }

  private def requireColor(attachment: VulkanAttachment): Unit = {
    val view = attachment.view
    require(!view.format.depth, s"the pass \"$label\" has $view of ${view.format} among its colours, it goes into `depth`")
    require(!attachment.load.isInstanceOf[VulkanLoad.ClearDepth], s"the pass \"$label\" clears $view as a depth, VulkanLoad.Clear is for a colour")
    require(attachment.resolve == null || attachment.resolve.isInstanceOf[VulkanResolve.Average],
      s"the pass \"$label\" resolves $view by ${attachment.resolve}, VulkanResolve.Average is for a colour")
  }

  private def requireDepth(attachment: VulkanAttachment): Unit = {
    val view = attachment.view
    require(view.format.depth, s"the pass \"$label\" has $view of ${view.format} for its depth")
    require(!attachment.load.isInstanceOf[VulkanLoad.Clear], s"the pass \"$label\" clears $view as a colour, VulkanLoad.ClearDepth is for a depth")
    attachment.resolve match {
      case _: VulkanResolve.Average =>
        throw new IllegalArgumentException(s"the pass \"$label\" takes the average of $view, a depth is resolved by Sample0, Min or Max")
      case _: (VulkanResolve.Min | VulkanResolve.Max) if !view.image.device.has(VulkanFeature.DepthResolveMinMax) =>
        throw new VulkanException(s"the pass \"$label\": ${view.image.device} resolves $view by Sample0 only, " +
          "ask device.has(VulkanFeature.DepthResolveMinMax) first")
      case _ =>
    }
  }

  private def requireSamples(attachment: VulkanAttachment): Unit = {
    val (view, resolve, samples) = (attachment.view, attachment.resolve, attachment.view.image.info.samples)
    require(samples == first.image.info.samples,
      s"the pass \"$label\" draws into $first of ${first.image.info.samples} samples and into $view of $samples: they must be equal")
    if (resolve != null) {
      val to = resolve.to
      require(samples > 1 && to.image.info.samples == 1 && to.format == view.format,
        s"the pass \"$label\" resolves $view, ${view.format} of $samples samples, into $to, ${to.format} of ${to.image.info.samples}: " +
          "many samples go into one of the same format")
    }
  }

  private def sizeOf(view: VulkanImageView): String = s"${view.width}x${view.height}x${view.layerCount}"
}
