package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.{read, withScope}
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10.vkCmdCopyBuffer
import org.lwjgl.vulkan.VkBufferCopy
import org.scalatest.Assertions.{assert, intercept}

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** another process of [[VulkanLayerSuite]], whose environment says where layers are looked for */
object VulkanLayerProbe {
  /** the machine has not what is asked about */
  val cannot = 3

  def main(args: Array[String]): Unit = args(0) match {
    case "no layer" =>
      for (why <- refusal(VulkanValidation.Off)) end(why)
      for (validation <- Seq(VulkanValidation.Core, VulkanValidation.GpuAssisted)) assert(refusal(validation).get.contains("is not installed"))
    case "old layer" =>
      for (why <- refusal(VulkanValidation.Core)) end(why)
      Using.resource(new VulkanInstance("old", VulkanValidation.Core)) { instance =>
        val version = VulkanInstance.versionText(instance.layerVersion)
        val less = instance.lessValidation
        if (less == null) end(s"the layer of this system is $version, no old one")
        assert(less.contains(version))
        assert(refusal(VulkanValidation.GpuAssisted).get.contains(s"$version is too old for VulkanValidation.GpuAssisted"))
        Using.resource(new VulkanDevice(instance))(checkOld(using _))
      }
  }

  /** what is said beforehand, after a look that the constructor throws the same */
  def refusal(validation: VulkanValidation): Option[String] = {
    val beforehand = Option(VulkanInstance.refusal(validation))
    val thrown = try {
      new VulkanInstance("asked", validation).close()
      None
    } catch { case e: VulkanException => Some(e.getMessage) }
    assert(beforehand == thrown)
    beforehand
  }

  private def checkOld(using device: VulkanDevice): Unit = withScope { scope =>
    val from = scope(new VulkanBuffer[Int]("test/from", 4))
    val to = scope(new VulkanBuffer[Int]("test/to", 4))
    device.uploads.write(from.all)(i => i + 1)
    device.queue.run("test/clear") { list =>
      list.copy(from.all, to.all)
      list.clear(from, first = 0, count = 4)
      list.copy(from.slice(0, 2), to.slice(0, 2))
    }
    assert(read(to.all) == Seq(0, 0, 3, 4))

    val depth = VulkanImageInfo("test/depth", VulkanFormat.D32Float, 16, 16, target = true)
    val many = scope(new VulkanImage(depth.copy(label = "test/many", samples = 4)))
    val one = scope(new VulkanImage(depth))
    val resolving = new VulkanRenderPass("test/resolving", ArraySeq.empty,
      VulkanAttachment(many.whole, VulkanLoad.ClearDepth(0.5f), store = false, VulkanResolve.Sample0(one.whole)))
    device.queue.run("test/resolve")(_.render(resolving)(_ => ())).await()
    device.instance.messages.throwKept()

    val times = 12
    for (_ <- 1 to times) VulkanInvalidUse.bufferOfNoBytes(device)
    val first = intercept[VulkanValidationException](device.instance.messages.throwKept())
    assert(first.getMessage.nn.contains("VUID-VkBufferCreateInfo-size") && first.getSuppressed.length == times - 1)

    val unordered = intercept[VulkanValidationException](device.queue.run("test/unordered") { list =>
      for (_ <- 1 to 2) copyUnordered(list, from, to)
    })
    assert(unordered.getMessage.nn.contains("SYNC-HAZARD-WRITE-AFTER-WRITE"))
  }

  private def copyUnordered(list: VulkanCommandList, from: VulkanBuffer[Int], to: VulkanBuffer[Int]): Unit = Using.resource(MemoryStack.stackPush()) { stack =>
    vkCmdCopyBuffer(list.vk, from.handle, to.handle, VkBufferCopy.calloc(1, stack).size(from.all.bytes))
  }

  private def end(why: String): Nothing = {
    println(why)
    System.exit(cannot)
    throw new IllegalStateException(why)
  }
}
