package me.kright.prostor.scene.cull

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.view.ViewGroup
import me.kright.prostor.scene.gpu.ScratchBuffer
import me.kright.prostor.scene.SceneDraws
import me.kright.prostor.vulkan.struct.GpuAddress
import me.kright.prostor.vulkan.{DrawIndexed, VulkanCommandList, VulkanDevice, VulkanSlice}

import scala.collection.immutable.ArraySeq

/** The blended objects of a [[SceneDraws]], for each display from the farthest to the nearest, those too that it does not see: a command
 * each, empty for these. */
private[scene] final class BlendedDraws(using VulkanDevice) extends AutoCloseable {
  private val orders = ArraySeq.fill(SceneDraws.mostLists)(new BlendedOrder)
  /** by display; those of one eye share an order */
  private val orderOf = new Array[Int](SceneDraws.mostLists)
  private var ofSelection = new BlendedObjects

  /** display after display */
  val commands: ScratchBuffer[DrawIndexed] = new ScratchBuffer("scene/blended")
  /** the same for the objects, the instances of the commands */
  var drawn: GpuAddress[DrawnObject] = GpuAddress(0)

  /** for each display */
  def size: Int = ofSelection.size

  def bucketAt(display: Int, i: Int): Int = ofSelection.bucketOf(orders(orderOf(display))(i))

  def commandsOf(display: Int, first: Int, count: Int): VulkanSlice[DrawIndexed] = commands.buffer.slice(display * size + first, count)

  def sort(list: VulkanCommandList, objects: BlendedObjects, groups: ArraySeq[ViewGroup]): Unit = {
    ofSelection = objects
    if (size == 0) return
    for (display <- FastRange(groups.length)) {
      val eye = BlendedOrder.eyeOf(groups(display))
      orderOf(display) = groups.indexWhere(BlendedOrder.eyeOf(_) == eye)
      if (orderOf(display) == display) orders(display).sort(objects.centers, eye)
    }
    drawn = list.write(groups.length * size)(k => DrawnObject(objects.slotOf(orders(orderOf(k / size))(k % size)), eighths = 0))
    commands.reserve(groups.length * size)
  }

  override def close(): Unit = commands.close()
}
