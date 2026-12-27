package me.kright.prostor.scene.gpu

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.scene.ImageBudget
import me.kright.prostor.vulkan.{VulkanDevice, VulkanImage, VulkanImageInfo}

/** An image and its place in the [[ImageBudget]].
 *
 * @param name for a refusal */
private[scene] final class SceneImage(name: String, info: VulkanImageInfo, budget: ImageBudget)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val image: VulkanImage = scope(new VulkanImage(info))
  scope.closeOnFailure(budget.take(name, image.allocatedBytes))

  override def close(): Unit = {
    scope.close()
    // after the image in the same queue
    budget.giveLater(image.allocatedBytes)
  }
}
