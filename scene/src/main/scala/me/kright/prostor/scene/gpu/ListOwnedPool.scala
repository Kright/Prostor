package me.kright.prostor.scene.gpu

import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice}

import scala.collection.mutable.ArrayBuffer

/** As many `T` as lists use at once. By tickets and not by `lifetimes.closeLater`, which makes an object at every call. Any thread. */
private[prostor] final class ListOwnedPool[T <: ListOwned](make: () => T)(using VulkanDevice) extends AutoCloseable {
  private val all = ArrayBuffer[T]()

  /** one that no other list uses; it is back when `list` is done or given up */
  def take(list: VulkanCommandList): T = synchronized {
    var i = 0
    while (i < all.length && !all(i).isFree) i += 1
    if (i == all.length) all += make()
    all(i).giveTo(list)
    all(i)
  }

  def size: Int = synchronized(all.length)

  override def close(): Unit = synchronized {
    all.foreach(_.close())
    all.clear()
  }
}
