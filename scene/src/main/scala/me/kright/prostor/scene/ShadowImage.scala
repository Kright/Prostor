package me.kright.prostor.scene

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** A square of depths in 16 bits that shaders compare with; nearer to the light is greater. */
final class ShadowImage(label: String, val side: Int)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val image: VulkanImage = scope(new VulkanImage(VulkanImageInfo(label, VulkanFormat.D16, side, side, target = true)))

  /** empties the rectangle that is drawn into */
  val cleared: VulkanRenderPass = new VulkanRenderPass(label, ArraySeq.empty, VulkanAttachment(image.whole, VulkanLoad.ClearDepth(0f)))

  /** draws over what is there; refused as long as nothing is */
  val kept: VulkanRenderPass = new VulkanRenderPass(label, ArraySeq.empty, VulkanAttachment(image.whole, VulkanLoad.Keep))

  /** for many maps in one pass, each `within` its rectangle and emptied by `clearDepth`: [[kept]], or [[cleared]] if nothing was drawn yet */
  def continued(list: VulkanCommandList): VulkanRenderPass = if (list.holds(image)) kept else cleared

  override def close(): Unit = scope.close()
}


object ShadowImage {
  /** what pipelines that draw shadows are made for */
  val formats: VulkanTargetFormats = VulkanTargetFormats(ArraySeq.empty, VulkanFormat.D16)
}
