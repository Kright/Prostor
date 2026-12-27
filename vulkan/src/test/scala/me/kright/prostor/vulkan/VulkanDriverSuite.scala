package me.kright.prostor.vulkan

import org.scalatest.funsuite.AnyFunSuite

/** What a driver does that is unloaded and loaded again */
class VulkanDriverSuite extends AnyFunSuite {
  test("after an instance has been closed the next ones compile pipelines, whatever the program keeps for its threads in between") {
    assertAlive("again")
  }

  test("the last instance may be closed by another thread than has made it") {
    assertAlive("elsewhere")
  }

  private def assertAlive(task: String): Unit = {
    val (status, text) = VulkanTestProcess.run(VulkanDriverProbe, Seq(task))
    if (status == VulkanDriverProbe.noCard) cancel(text)
    assert(status == 0, text)
  }
}
