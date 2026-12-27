package me.kright.prostor.vulkan

import scala.collection.mutable.ArrayBuffer

/** Things that stay from list to list and are written anew by the next one. A list holds those that it reads, until it is submitted or given up: what it needs besides goes into others.
 * Lists are submitted in the order in which they come here. One thread at a time.
 *
 * @param onGivenUp what such a list was to write is not there */
final class VulkanHeldPool[T <: AutoCloseable](make: () => T, onGivenUp: VulkanCommandList => Unit) extends VulkanListWatcher, AutoCloseable {
  private val things = ArrayBuffer[T]()
  /** beside each: the last list that holds it, null for none */
  private val holders = ArrayBuffer[VulkanCommandList | Null]()

  def size: Int = things.length

  def apply(index: Int): T = things(index)

  /** one that `list` does not hold: another one is made if it holds all */
  def freeFor(list: VulkanCommandList): T = {
    var i = 0
    while (i < things.length) {
      if (holders(i) ne list) return things(i)
      i += 1
    }

    val made = make()
    things += made
    holders += null
    made
  }

  /** @return false if the list holds it already */
  def give(thing: T, list: VulkanCommandList): Boolean = {
    if (holders(indexOf(thing)) eq list) return false

    if (!isHolder(list)) list.watch(this)
    holders(indexOf(thing)) = list
    true
  }

  override def close(): Unit = things.foreach(_.close())

  override protected[vulkan] def submitted(list: VulkanCommandList): Unit = release(list)

  override protected[vulkan] def givenUp(list: VulkanCommandList): Unit = {
    release(list)
    onGivenUp(list)
  }

  private def indexOf(thing: T): Int = {
    var i = 0
    while (things(i) ne thing) i += 1
    i
  }

  private def isHolder(list: VulkanCommandList): Boolean = {
    var i = 0
    while (i < holders.length) {
      if (holders(i) eq list) return true
      i += 1
    }
    false
  }

  private def release(list: VulkanCommandList): Unit = {
    var i = 0
    while (i < holders.length) {
      if (holders(i) eq list) holders(i) = null
      i += 1
    }
  }
}
