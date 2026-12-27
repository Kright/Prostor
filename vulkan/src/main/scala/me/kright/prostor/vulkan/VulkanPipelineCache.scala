package me.kright.prostor.vulkan

import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VkPipelineCacheCreateInfo

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** What the driver has made of the shaders of a program, kept in a file of [[VulkanNeeds.pipelineFolder]] for its next run; without a folder it does nothing. Any thread.
 *
 * Nothing that is wrong with the file or the folder is thrown, [[trouble]] tells it: a file that is broken or was left by another driver is as none. Several programs may have one folder: what others have
 * written since is kept by [[save]]. */
final class VulkanPipelineCache private[vulkan](device: VulkanDevice, folder: Path | Null) extends AutoCloseable {
  private val kept: VulkanPipelineFile | Null = if (folder == null) null else new VulkanPipelineFile(folder, device.physical)
  private val made = new AtomicInteger
  @volatile private var whyNot: String | Null = null
  @volatile private var saved = 0
  // under the lock
  private var isClosed = false

  /** `VkPipelineCache`, 0 without a folder */
  val handle: Long = if (kept == null) VK_NULL_HANDLE else create(readFrom(kept))

  /** null without a folder */
  def file: Path | Null = if (kept == null) null else kept.path

  /** what the driver holds in it by now, 0 without a folder */
  def bytes: Int = if (kept == null) 0 else dataOf(handle).remaining

  /** pipelines asked of the driver since the last [[save]], those that were in the file too */
  def unsaved: Int = made.get - saved

  /** what was wrong with the file or the folder, the last of it; null for nothing */
  def trouble: String | Null = whyNot

  /** Writes the file if a pipeline was made since the last time. It takes tens of milliseconds: beside the frames. Who is killed in the middle leaves the file of before. */
  def save(): Unit = synchronized {
    val count = made.get
    if (kept != null && !isClosed && count != saved) {
      saved = count
      try {
        val others = if (kept.isOfOthers) readFrom(kept) else null
        if (others == null) kept.write(dataOf(handle)) else kept.write(mergedWith(others))
      } catch {
        case e: IOException => whyNot = s"pipelines are not kept in ${kept.path}: $e"
      }
    }
  }

  /** saves too */
  override def close(): Unit = synchronized {
    save()
    isClosed = true
    if (handle != VK_NULL_HANDLE) vkDestroyPipelineCache(device.vk, handle, null)
  }

  /** [[handle]], for a pipeline that is made by it now */
  private[vulkan] def handleForOne(): Long = {
    made.incrementAndGet()
    handle
  }

  private def readFrom(file: VulkanPipelineFile): ByteBuffer | Null = {
    try file.read() catch {
      case e: IOException =>
        whyNot = s"pipelines of the last run are not taken from ${file.path}: ${e.getMessage}"
        null
    }
  }

  /** into neither of the two: others may be making pipelines by one of them now */
  private def mergedWith(data: ByteBuffer): ByteBuffer = {
    val both = ArraySeq(create(data), create(null))
    try {
      Using.resource(MemoryStack.stackPush()) { stack =>
        VulkanCall.check(vkMergePipelineCaches(device.vk, both(1), stack.longs(both(0), handle)), "vkMergePipelineCaches")
      }
      dataOf(both(1))
    } finally both.foreach(vkDestroyPipelineCache(device.vk, _, null))
  }

  private def create(data: ByteBuffer | Null): Long = VulkanCall.handle("vkCreatePipelineCache") { (stack, made) =>
    vkCreatePipelineCache(device.vk, VkPipelineCacheCreateInfo.calloc(stack).sType$Default().pInitialData(data), null, made)
  }

  /** more may come between the two calls */
  private def dataOf(cache: Long): ByteBuffer = Using.resource(MemoryStack.stackPush()) { stack =>
    val size = stack.mallocPointer(1)
    var data: ByteBuffer | Null = null
    while (data == null) {
      VulkanCall.check(vkGetPipelineCacheData(device.vk, cache, size, null), "vkGetPipelineCacheData")
      val room = ByteBuffer.allocateDirect(Math.toIntExact(size.get(0)))
      val result = vkGetPipelineCacheData(device.vk, cache, size, room)
      if (result != VK_INCOMPLETE) {
        VulkanCall.check(result, "vkGetPipelineCacheData")
        data = room.limit(Math.toIntExact(size.get(0)))
      }
    }
    data
  }
}
