package me.kright.prostor.vulkan

import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10.*

import scala.util.Using

/** Whether anything of some draws has passed the depth, for the CPU, by questions of one list: [[VulkanRenderCommands.asking]].
 *
 * @param count  of questions
 * @param layers of the passes they are asked in */
final class VulkanSamplesPassed(label: String, list: VulkanCommandList, val count: Int, val layers: Int = 1)
                               (using VulkanDevice) extends VulkanResource(label), VulkanListWatcher {
  require(count > 0 && layers > 0, s"$label: $count questions in $layers layers")
  list.requireBetweenBrackets()

  val pool: Long = scope(new VulkanQueryPool(device, VK_QUERY_TYPE_OCCLUSION, count * layers)).handle
  made()
  @volatile private var askedWith = VulkanTicket.done
  /** null once it is submitted or given up: the queue uses the object again */
  @volatile private var askedIn: VulkanCommandList | Null = list
  vkCmdResetQueryPool(list.vk, pool, 0, count * layers)
  list.watch(this)

  /** waits for the list; false too for a question that was not asked */
  def await(): Array[Boolean] = {
    if (askedWith == VulkanTicket.done) throw new IllegalStateException(s"$label is awaited and its list is not submitted")
    askedWith.await()
    Using.resource(MemoryStack.stackPush()) { stack =>
      // a value and whether it is there
      val result = stack.mallocInt(2)
      Array.tabulate(count) { question =>
        (0 until layers).exists { layer =>
          val got = vkGetQueryPoolResults(device.vk, pool, question * layers + layer, 1, result, 2 * Integer.BYTES, VK_QUERY_RESULT_WITH_AVAILABILITY_BIT)
          if (got != VK_NOT_READY) VulkanCall.check(got, "vkGetQueryPoolResults")
          result.get(1) != 0 && result.get(0) != 0
        }
      }
    }
  }

  private[vulkan] def requireAskedIn(asking: VulkanCommandList): Unit = {
    if (askedIn ne asking) throw new IllegalStateException(s"the list \"${asking.label}\" asks $label, which was made for another list")
  }

  override def allocatedBytes: Long = 0

  override def shape: String = s"$count questions, $layers layers"

  override protected[vulkan] def submitted(list: VulkanCommandList): Unit = {
    askedWith = list.ticket
    askedIn = null
  }

  override protected[vulkan] def givenUp(list: VulkanCommandList): Unit = askedIn = null
}
