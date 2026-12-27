package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VK10.vkCreateInstance

import scala.collection.immutable.ArraySeq

class VulkanDevicesSuite extends VulkanDeviceSuite {
  private val everything = VulkanNeeds(features = VulkanFeature.values.toSet)

  cardTest("a card tells its name, its driver and what it lacks") { card =>
    info(s"$card, ${card.driver}, ${card.uuid}${if (card.discrete) ", discrete" else ""}; the validation layer is ${VulkanInstance.versionText(card.instance.layerVersion)}")
    info(s"lacks: ${card.missing(everything).mkString("; ")}")
    assert(card.name.nonEmpty && card.uuid.getMostSignificantBits != 0L)
    assert(card.instance.devices.map(_.uuid).distinct.length == card.instance.devices.length)
    assert(card.missing(VulkanNeeds()).isEmpty)
  }

  test("the discrete cards are first") {
    val discrete = started.devices.map(_.discrete)
    assert(discrete == discrete.sortBy(!_))
  }

  test("an instance is made by the function it is given, with its own extensions") {
    started
    var asked = Seq.empty[String]
    val instance = new VulkanInstance(
      appName = "given function",
      validation = VulkanValidation.Off,
      extensions = ArraySeq("VK_KHR_surface"),
      make = (info, handle) => {
        val names = info.ppEnabledExtensionNames().nn
        asked = Seq.tabulate(names.remaining())(names.getStringUTF8(_))
        vkCreateInstance(info, null, handle)
      })
    instance.close()
    assert(asked.contains("VK_KHR_surface"))
  }

  test("an extension nobody has is an error by name, and nothing is left of the instance") {
    started
    val thrown = intercept[VulkanException](new VulkanInstance("no such extension", VulkanValidation.Off, ArraySeq("VK_PROSTOR_none")))
    assert(thrown.getMessage == "vkCreateInstance: VK_ERROR_EXTENSION_NOT_PRESENT")
  }

  cardTest("the checks inside shaders are set up without a message") { card =>
    val refusal = VulkanInstance.refusal(VulkanValidation.GpuAssisted)
    if (refusal != null) cancel(refusal)
    val instance = new VulkanInstance("checks in shaders", VulkanValidation.GpuAssisted)
    new VulkanDevice(instance, on = instance.devices.find(_.uuid.equals(card.uuid)).get).close()
    instance.close()
  }

  private def started: VulkanInstance = vulkan match {
    case why: String => cancel(why)
    case instance: VulkanInstance if instance.devices.isEmpty => cancel("no device of Vulkan on this machine")
    case instance: VulkanInstance => instance
  }
}
