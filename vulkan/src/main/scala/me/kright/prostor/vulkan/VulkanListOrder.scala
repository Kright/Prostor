package me.kright.prostor.vulkan

import scala.collection.mutable.ArrayBuffer

/** Lists that change the same thing on the GPU one after another, so each counts on all that came before it: what a list does with shared
 * buffers, others do not know. A submit that would break the order is refused before anything is sent. Any thread. */
final class VulkanListOrder extends VulkanListWatcher {
  /** neither submitted nor given up */
  private val lists = ArrayBuffer[VulkanCommandList]()
  /** beside each: the label of one that it counted on and that was given up, null for none */
  private val lost = ArrayBuffer[String | Null]()

  /** `list` counts on all that are here; again for the last one it changes nothing */
  def next(list: VulkanCommandList): Unit = synchronized {
    val index = indexOf(list)
    if (index < 0) {
      list.watch(this)
      list.orders += this
      lists += list
      lost += null
    }
    else if (index < lists.length - 1) {
      throw new IllegalStateException(s"the list \"${list.label}\" comes after the list \"${lists(index + 1).label}\", which counts on it already")
    }
  }

  /** @param submit the lists of one submit, `list` is at `index` */
  private[vulkan] def requireKept(list: VulkanCommandList, submit: java.util.ArrayList[VulkanCommandList], index: Int): Unit = synchronized {
    var i = 0
    while (lists(i) ne list) {
      val place = submit.indexOf(lists(i))
      if (place < 0 || place > index) {
        throw new IllegalStateException(s"the list \"${list.label}\" counts on the list \"${lists(i).label}\", which is not submitted before it")
      }
      i += 1
    }
    val missing = lost(i)
    if (missing != null) {
      throw new IllegalStateException(s"the list \"${list.label}\" counts on the list \"$missing\", which was given up: it is to be given up too")
    }
  }

  override protected[vulkan] def submitted(list: VulkanCommandList): Unit = synchronized(remove(indexOf(list)))

  override protected[vulkan] def givenUp(list: VulkanCommandList): Unit = synchronized {
    val index = indexOf(list)
    remove(index)
    var i = index
    while (i < lists.length) {
      if (lost(i) == null) lost(i) = list.label
      i += 1
    }
  }

  private def indexOf(list: VulkanCommandList): Int = {
    var i = lists.length - 1
    while (i >= 0 && (lists(i) ne list)) i -= 1
    i
  }

  private def remove(index: Int): Unit = {
    lists.remove(index)
    lost.remove(index)
  }
}
