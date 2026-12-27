package me.kright.prostor.vulkan

import org.scalatest.funsuite.AnyFunSuite

import scala.util.Using

/** no instance is held here, so drivers are unloaded between two of them, all but that of NVIDIA on Linux */
class VulkanInstancesSuite extends AnyFunSuite {
  private val times = 25

  test(s"$times instances, each made after the last is closed, find all cards of this run") {
    for (i <- 1 to times) {
      val instance = try new VulkanInstance("again", VulkanValidation.Off) catch {
        case e: VulkanException => cancel(e.getMessage)
      }
      Using.resource(instance) { instance =>
        val lost = VulkanSeenCards.ofThisRun.lost(VulkanSeenCards.of(instance))
        assert(lost.isEmpty, s"by the instance $i")
        if (instance.devices.isEmpty) cancel("no device of Vulkan on this machine")
      }
    }
  }
}
