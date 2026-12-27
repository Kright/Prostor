package me.kright.prostor.vulkan

import me.kright.gametools.util.closeOnFailure
import org.scalatest.events.{Event, TestFailed, TestSucceeded}
import org.scalatest.{Args, Suite}

import scala.collection.mutable.ArrayBuffer

/** a leak and a message of validation, both made on purpose, are caught: by the wrapper and by [[VulkanDeviceSuite]] */
class VulkanFailLoudlySuite extends VulkanDeviceSuite {
  cardTest("what is left open when its device is closed is named with the place it was made at, and is freed") { card =>
    val device = new VulkanDevice(card.instance, on = card)
    val left = new VulkanTestFence("test/left/fence")(using device)
    new VulkanTestFence("test/closed")(using device).close()

    val leak = intercept[VulkanLeakException](device.close())
    assert(leak.getMessage == s"$card: 1 left open, 0 B\n  test/left/fence: a fence, 0 B")
    val made = leak.getSuppressed.toSeq
    assert(made.map(_.getMessage) == Seq("test/left/fence was made here"))
    assert(made.head.getStackTrace.exists(_.getClassName.startsWith(getClass.getName)))

    // the layer would name a fence that outlived its device
    card.instance.messages.throwKept()
    left.close()
    assert(intercept[IllegalStateException](new VulkanTestFence("test/late")(using device)).getMessage == s"the Vulkan device $card is closed")
    device.close()
  }

  deviceTest("a constructor that throws halfway leaves nothing") {
    val freed = ArrayBuffer[String]()
    val thrown = intercept[IllegalStateException] {
      new VulkanTestResource("test/half") {
        scope.onClose(freed += "first step")
        scope.closeOnFailure(throw new IllegalStateException("second step"))
        made()
      }
    }
    assert(thrown.getMessage == "second step" && freed == Seq("first step"))
    assert(device.lifetimes.live.isEmpty && device.lifetimes.waitingCount == 0)
  }

  cardTest("a message of validation has its id and the stack of the call at fault") { card =>
    val device = new VulkanDevice(card.instance, on = card)
    VulkanInvalidUse.bufferOfNoBytes(device)
    VulkanInvalidUse.bufferOfNoBytes(device)

    val thrown = intercept[VulkanValidationException](card.instance.messages.throwKept())
    assert(thrown.getMessage.startsWith("VUID-VkBufferCreateInfo-size-00912: "))
    assert(thrown.getStackTrace.exists(_.getClassName.contains("VulkanInvalidUse")))
    assert(thrown.getSuppressed.length == 1)
    card.instance.messages.throwKept()
    device.close()
  }

  cardTest("a message of validation is not cut after ten of its id") { card =>
    val device = new VulkanDevice(card.instance, on = card)
    for (_ <- 1 to 15) VulkanInvalidUse.bufferOfNoBytes(device)
    assert(intercept[VulkanValidationException](card.instance.messages.throwKept()).getSuppressed.length == 14)
    device.close()
  }

  cardTest("a message nobody threw is thrown by the close of the device, beside a leak") { card =>
    val device = new VulkanDevice(card.instance, on = card)
    VulkanInvalidUse.bufferOfNoBytes(device)
    assert(intercept[VulkanValidationException](device.close()).getMessage.contains("VUID-VkBufferCreateInfo-size-00912"))

    val leaking = new VulkanDevice(card.instance, on = card)
    new VulkanTestFence("test/left")(using leaking)
    VulkanInvalidUse.bufferOfNoBytes(leaking)
    val leak = intercept[VulkanLeakException](leaking.close())
    assert(leak.getSuppressed.exists(_.isInstanceOf[VulkanValidationException]))
  }

  test("the bench fails the test that leaves a resource open or gets a message, and the test after it is clean") {
    vulkan match {
      case why: String => cancel(why)
      case instance: VulkanInstance =>
        val cards = instance.devices.count(!VulkanDeviceSuite.isLeftOut(_))
        val leaking = eventsOf(new VulkanFaultySuite(device => new VulkanTestFence("test/left")(using device)))
        assert(leaking.collect { case failed: TestFailed => failed.message } == Seq.fill(cards)("not closed: test/left (a fence)"))
        assert(leaking.count(_.isInstanceOf[TestSucceeded]) == cards)

        val invalid = eventsOf(new VulkanFaultySuite(VulkanInvalidUse.bufferOfNoBytes))
        val messages = invalid.collect { case failed: TestFailed => failed.message }
        assert(messages.length == cards && messages.forall(_.startsWith("VUID-VkBufferCreateInfo-size-00912")))
        assert(invalid.count(_.isInstanceOf[TestSucceeded]) == cards)
    }
  }

  private def eventsOf(suite: Suite): Seq[Event] = {
    val events = ArrayBuffer[Event]()
    suite.run(None, Args(event => events += event))
    events.toSeq
  }
}


/** not discovered by the build: it takes a parameter */
private final class VulkanFaultySuite(fault: VulkanDevice => Unit) extends VulkanDeviceSuite {
  deviceTest("at fault") {
    fault(device)
  }

  deviceTest("after it") {
    assert(device.lifetimes.live.isEmpty)
  }
}
