package me.kright.prostor.scene.question

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.scene.SceneViews
import me.kright.prostor.view.HdrPicture
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** The numbers of a [[SceneView]], as many as `picture` has samples. */
private[scene] final class ViewNumbers(picture: HdrPicture)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  /** the average of the samples */
  val resolved: VulkanImage = scope.addOrCloseScope(image("resolved", samples = 1))

  val pass: VulkanRenderPass = {
    val nothing = VulkanLoad.Clear(0f, 0f, 0f, 0f)
    val color =
      if (picture.samples == 1) VulkanAttachment(resolved.whole, nothing)
      else VulkanAttachment(scope.addOrCloseScope(image("samples", picture.samples)).whole, nothing, store = false, resolve = VulkanResolve.Average(resolved.whole))
    new VulkanRenderPass("view", ArraySeq(color), VulkanAttachment(picture.depth.whole, VulkanLoad.Keep))
  }

  def isOver(other: HdrPicture): Boolean = picture eq other

  override def close(): Unit = scope.close()

  private def image(name: String, samples: Int): VulkanImage =
    new VulkanImage(VulkanImageInfo(s"${picture.label}/view/$name", SceneViews.format, picture.width, picture.height,
      layers = if (picture.layers == 1) 0 else picture.layers, samples = samples, target = true))
}
