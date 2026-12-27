package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VK10.{VK_ERROR_DEVICE_LOST, vkCreateDevice}
import org.lwjgl.vulkan.VkPhysicalDeviceFeatures2

import scala.collection.immutable.ArraySeq

class VulkanFeaturesSuite extends VulkanDeviceSuite {
  private def withDevice(device: VulkanDevice)(body: VulkanDevice => Unit): Unit = {
    try body(device) finally device.close()
  }

  deviceTest("a device has what its card has") {
    assert(device.features == device.physical.features)
    assert(VulkanFeature.values.forall(feature => device.has(feature) == device.physical.features.contains(feature)))
  }

  cardTest("a feature hidden by `without` is not switched on, the others stay") { card =>
    for (hidden <- card.features) {
      withDevice(new VulkanDevice(card.instance, VulkanNeeds(without = Set(hidden)), card)) { device =>
        assert(device.features == card.features - hidden)
      }
    }
  }

  cardTest("the bit of a hidden feature is not in the struct Vulkan is given, the needed ones are") { card =>
    var anisotropy = Seq.empty[Boolean]
    var storageIndexing = Seq.empty[Boolean]
    for (without <- Seq(Set.empty, Set(VulkanFeature.SamplerAnisotropy))) {
      withDevice(new VulkanDevice(card.instance, VulkanNeeds(without = without), card, make = (physical, info, handle) => {
        val enabled = VkPhysicalDeviceFeatures2.create(info.pNext()).features()
        anisotropy :+= enabled.samplerAnisotropy()
        storageIndexing :+= enabled.shaderStorageImageArrayDynamicIndexing()
        vkCreateDevice(physical, info, null, handle)
      }))(_ => ())
    }
    assert(anisotropy == Seq(card.features.contains(VulkanFeature.SamplerAnisotropy), false))
    assert(storageIndexing == Seq(true, true))
  }

  cardTest("what a card lacks is refused by the names of Vulkan, all at once") { card =>
    // the instance of the tests has no extension of a surface
    val needs = VulkanNeeds(features = Set(VulkanFeature.Swapchain), extensions = ArraySeq("VK_PROSTOR_none"))
    val refused = intercept[VulkanException](new VulkanDevice(card.instance, needs, card)).getMessage
    assert(refused == s"$card: no `VK_KHR_swapchain`, the program needs VulkanFeature.Swapchain; no `VK_PROSTOR_none`, the program needs this extension")

    val ofAll = intercept[VulkanException](new VulkanDevice(card.instance, needs)).getMessage
    assert(ofAll.linesIterator.map(_.takeWhile(_ != ':')).toSeq == card.instance.devices.map(_.name))
  }

  cardTest("a feature the wrapper always needs is refused with its reason") { card =>
    val lines = VulkanNeeds.always.map(need => VulkanNeeds.lacking(need))
    assert(lines.contains("no `descriptorIndexing`, needed for the table of textures"))
    assert(card.lackingAlways.isEmpty)
  }

  test("a feature both needed and hidden is refused") {
    val refused = intercept[IllegalArgumentException] {
      VulkanNeeds(features = Set(VulkanFeature.DepthClamp), without = Set(VulkanFeature.DepthClamp))
    }
    assert(refused.getMessage.contains("both needed and hidden: DepthClamp"))
  }

  cardTest("an error of the function that makes the device is thrown by name") { card =>
    val thrown = intercept[VulkanException](new VulkanDevice(card.instance, on = card, make = (_, _, _) => VK_ERROR_DEVICE_LOST))
    assert(thrown.getMessage == "vkCreateDevice: VK_ERROR_DEVICE_LOST")
  }
}
