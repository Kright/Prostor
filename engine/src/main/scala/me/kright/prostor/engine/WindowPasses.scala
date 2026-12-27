package me.kright.prostor.engine

import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** The passes that go over what each window of an app shows, by the window: one is made anew when its image is another one. */
private[engine] final class WindowPasses(label: String) {
  private val passes = ArrayBuffer[VulkanRenderPass]()

  /** windows are asked for in their order */
  def into(shown: VulkanImage, window: Int): VulkanRenderPass = {
    if (window == passes.length || (passes(window).views(0).image ne shown)) {
      val pass = new VulkanRenderPass(label, ArraySeq(VulkanAttachment(shown.whole, VulkanLoad.Keep)))
      if (window == passes.length) passes += pass else passes(window) = pass
    }
    passes(window)
  }
}
