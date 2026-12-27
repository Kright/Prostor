package me.kright.prostor.vulkan

import org.scalatest.{Canceled, Outcome}

import java.nio.file.Files

/** which validation layers will do */
class VulkanLayerSuite extends VulkanDeviceSuite {
  override def withFixture(test: NoArgTest): Outcome = vulkan match {
    case why: String if why.contains("VK_ERROR_INCOMPATIBLE_DRIVER") => Canceled(s"no driver of Vulkan: $why")
    case _ => super.withFixture(test)
  }

  test("what is refused is known beforehand, in the words of the constructor") {
    for (validation <- VulkanValidation.values) VulkanLayerProbe.refusal(validation)
    vulkan match {
      case why: String => assert(VulkanLayerProbe.refusal(VulkanValidation.Core).contains(why))
      case _: VulkanInstance => assert(VulkanLayerProbe.refusal(VulkanValidation.Core).isEmpty)
    }
  }

  test("without the layer validation is refused with what to do, and an instance without validation is not") {
    val empty = Files.createTempDirectory("prostor-no-layers")
    try assertRight("no layer", Map("VK_LAYER_PATH" -> empty.toString, "VK_ADD_LAYER_PATH" -> null)) finally Files.delete(empty)
  }

  test("an old layer of the system finds what it can, and is not believed where it is wrong") {
    assertRight("old layer", Map("VK_ADD_LAYER_PATH" -> null))
  }

  private def assertRight(task: String, environment: Map[String, String | Null]): Unit = {
    val (status, text) = VulkanTestProcess.run(VulkanLayerProbe, Seq(task), environment)
    if (status == VulkanLayerProbe.cannot) cancel(text)
    assert(status == 0, text)
  }
}
