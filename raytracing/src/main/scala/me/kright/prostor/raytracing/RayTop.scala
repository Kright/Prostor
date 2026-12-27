package me.kright.prostor.raytracing

import me.kright.prostor.scene.gpu.ListOwned
import me.kright.prostor.vulkan.*

import java.lang.foreign.MemorySegment

/** What one list traces through, and what the GPU has said while it was made: read by [[RayStructures]] some frames later. */
private[raytracing] final class RayTop(memory: VulkanStructureMemory)(using VulkanDevice) extends ListOwned {
  private var largest: VulkanStructure | Null = null
  private val answerRead = new VulkanReadback("rays/answer", RayAnswer.words * 4L)
  private var stampsRead: VulkanReadback | Null = null
  private var hasStamps = false
  /** it is not told yet what has come of it */
  private var isUntold = false
  private var isGivenUp = false
  /** of [[GatherPush]] */
  var time: Int = 0

  def structure: VulkanStructure = largest.nn

  /** @param room for instances */
  def begin(room: Int, time: Int): Unit = {
    isUntold = true
    isGivenUp = false
    hasStamps = false
    this.time = time
    val before = largest
    if (before == null || before.most < room) {
      // the room of the old one is for the new one; if there is none for that, none is left here
      largest = null
      if (before != null) before.close()
      largest = VulkanStructure.ofInstances("rays/top", memory, room + room / 2)
    }
  }

  def readAnswer(list: VulkanCommandList, answer: VulkanBuffer[Int]): Unit = list.read(answer.all, answerRead)

  def readStamps(list: VulkanCommandList, stamps: VulkanBuffer[Int]): Unit = {
    val before = stampsRead
    val into =
      if (before != null && before.bytes == stamps.all.bytes) before
      else {
        stampsRead = null
        if (before != null) before.close()
        new VulkanReadback("rays/stamps", stamps.all.bytes)
      }
    stampsRead = into
    hasStamps = true
    list.read(stamps.all, into)
  }

  def tell(): Unit = {
    isUntold = false
  }

  /** once it [[isAwaited]]; null of a list that was given up */
  def answer: MemorySegment | Null = if (isGivenUp) null else answerRead.await()

  /** the same, null too where they were not read */
  def stamps: MemorySegment | Null = if (isGivenUp || !hasStamps) null else stampsRead.nn.await()

  override def isFree(using VulkanDevice): Boolean = !isUntold && super.isFree

  override def givenUp(list: VulkanCommandList): Unit = {
    isGivenUp = true
    super.givenUp(list)
  }

  override def close(): Unit = {
    answerRead.close()
    val (ofStamps, ofThings) = (stampsRead, largest)
    if (ofStamps != null) ofStamps.close()
    if (ofThings != null) ofThings.close()
  }
}
