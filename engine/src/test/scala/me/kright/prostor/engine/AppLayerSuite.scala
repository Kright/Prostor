package me.kright.prostor.engine

import me.kright.prostor.vulkan.{VulkanInstance, VulkanTestProcess}
import org.scalatest.funsuite.AnyFunSuite

class AppLayerSuite extends AnyFunSuite {
  test("under an old validation layer the app draws, and tells once that less is checked") {
    val (status, text) = VulkanTestProcess.run(AppLayerProbe, environment = Map("VK_ADD_LAYER_PATH" -> null))
    if (status == AppLayerProbe.cannot) cancel(text)
    assert(status == 0, text)
    assert(text.linesIterator.count(_.startsWith(s"old layer: ${VulkanInstance.validationLayer} 1.")) == 1, text)
  }
}
