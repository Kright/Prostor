package me.kright.prostor.raytracing

import me.kright.prostor.scene.cull.WantedVersions
import me.kright.prostor.scene.gpu.ListOwned
import me.kright.prostor.vulkan.*

import java.lang.foreign.MemorySegment

/** What the GPU has said in one list of the versions that things want: read by [[RayStructures]] some frames later. */
private[raytracing] final class RayNews(using VulkanDevice) extends ListOwned {
  private val wantedRead = new VulkanReadback("rays/wanted", WantedVersions.words * 4L)
  private var stampsRead: VulkanReadback | Null = null
  private var hasStamps = false
  /** it is not told yet what has come of it */
  private var isUntold = false
  private var isGivenUp = false
  /** of the stamps */
  var time: Int = 0

  def begin(time: Int): Unit = {
    isUntold = true
    isGivenUp = false
    hasStamps = false
    this.time = time
  }

  def readWanted(list: VulkanCommandList, wanted: VulkanBuffer[Int]): Unit = list.read(wanted.all, wantedRead)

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

  /** as [[WantedVersions]] reads it, once it [[isAwaited]]; null of a list that was given up */
  def wanted: MemorySegment | Null = if (isGivenUp) null else wantedRead.await()

  /** the same, null too where they were not read */
  def stamps: MemorySegment | Null = if (isGivenUp || !hasStamps) null else stampsRead.nn.await()

  override def isFree(using VulkanDevice): Boolean = !isUntold && super.isFree

  override def givenUp(list: VulkanCommandList): Unit = {
    isGivenUp = true
    super.givenUp(list)
  }

  override def close(): Unit = {
    wantedRead.close()
    val ofStamps = stampsRead
    if (ofStamps != null) ofStamps.close()
  }
}
