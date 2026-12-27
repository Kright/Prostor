package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.GpuHandleKind

class VulkanSamplersSuite extends VulkanDeviceSuite {
  deviceTest("samplers equal in their state are one, others are others") {
    val infos = for {
      filter <- VulkanFilter.values.toSeq
      wrapU <- VulkanWrap.values
      compare <- VulkanCompare.values :+ null
    } yield VulkanSamplerInfo(filter, wrapU, VulkanWrap.Repeat, anisotropy = 1f, compare)

    val samplers = infos.map(device.samplers(_))
    assert(samplers.toSet.size == infos.size)
    assert(infos.map(info => device.samplers(info.copy())) == samplers)
    assert(infos.map(device.samplers.handleOf(_)).toSet.size == infos.size && infos.map(device.samplers(_)) == samplers)
    assert(samplers.forall(sampler => device.table.fault(GpuHandleKind.Sampler, sampler.index) == null))
  }

  deviceTest("an anisotropy the device has not is cut, and then infos are equal") {
    val largest = device.samplers.maxAnisotropy
    assert(device.samplers(VulkanSamplerInfo(anisotropy = 1000f)) == device.samplers(VulkanSamplerInfo(anisotropy = largest)))
    if (largest > 1f) assert(device.samplers(VulkanSamplerInfo(anisotropy = largest)) != device.samplers(VulkanSamplerInfo()))
  }

  cardTest("without SamplerAnisotropy there is none") { card =>
    withScope { scope =>
      val device = scope(new VulkanDevice(card.instance, VulkanNeeds(without = Set(VulkanFeature.SamplerAnisotropy)), card))
      assert(device.samplers(VulkanSamplerInfo(anisotropy = 16f)) == device.samplers(VulkanSamplerInfo()))
    }
  }

  cardTest("the 257th sampler and one of a closed device are refused") { card =>
    withScope { scope =>
      val device = scope(new VulkanDevice(card.instance, VulkanNeeds(features = Set(VulkanFeature.SamplerAnisotropy)), card))
      for (i <- 0 until 256) device.samplers(VulkanSamplerInfo(anisotropy = 1f + i / 256f))
      assert(intercept[VulkanException](device.samplers(VulkanSamplerInfo(anisotropy = 2f))).getMessage ==
        "a sampler: the table is full, `samplers` has 256 slots, always")
      device.close()
      assert(intercept[IllegalStateException](device.samplers(VulkanSamplerInfo())).getMessage == s"the Vulkan device $card is closed")
    }
  }

  test("an anisotropy under 1 is refused") {
    assert(intercept[IllegalArgumentException](VulkanSamplerInfo(anisotropy = 0f)).getMessage.contains("an anisotropy of 0.0, 1 is none"))
  }
}
