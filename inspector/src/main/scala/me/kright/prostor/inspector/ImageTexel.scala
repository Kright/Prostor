package me.kright.prostor.inspector

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuHandle

import java.lang.foreign.ValueLayout

/** The numbers of one texel of an image, which come a few frames after it was asked for. */
private[inspector] final class ImageTexel(painter: ImagePainter)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val target = scope(new ImageTarget("inspector/texel", VulkanFormat.Rgba32Float))
  private val readback = scope.addOrCloseScope(new VulkanReadback("inspector/texel", 16))
  private val stored = new Array[Float](4)

  private var askedX, askedY = -1
  private var isAsked, isOnItsWay = false
  private var unit = ""
  private var factor = 1f
  private var channels = 4

  /** the last that has come */
  var text = ""

  /** for the next [[record]]; from the left and from the top, in texels of the mip */
  def ask(x: Int, y: Int): Unit = {
    isAsked = true
    if (!isOnItsWay) {
      askedX = x
      askedY = y
    }
  }

  /** @param image what the painter has just painted */
  def record(list: VulkanCommandList, image: VulkanImage, mip: Int, layer: Int, look: ImageLook, isRaw: Boolean): Unit = {
    if (isAsked && !isOnItsWay && askedX < image.info.widthAt(mip) && askedY < image.info.heightAt(mip)) {
      val range = look.rangeOf(image, isRaw)
      unit = if (range eq look.numbers) "" else range.unit
      factor = look.factorOf(image, range)
      channels = image.info.format.channels
      val view = target.fit(1, 1)
      val fault = painter.paint(list, target.pass.nn, 0, 0, 1, 1, image,
        ImagePush(GpuHandle(0), mip, layer, askedX, askedY, 1, 1, ImagePainter.raw, 0f, 1f, 1f, channels))
      if (fault == null) {
        list.read(view, readback)
        isOnItsWay = true
      }
    }
    isAsked = false
  }

  /** the numbers that have come since the last call go into [[text]] */
  def poll(): Unit = {
    val bytes = if (isOnItsWay) readback.ready else null
    if (bytes != null) {
      isOnItsWay = false
      for (i <- stored.indices) stored(i) = bytes.getAtIndex(ValueLayout.JAVA_FLOAT, i)
      text = s"$askedX, $askedY: ${stored.take(channels).map(NumberText.short(_)).mkString("  ")}$measured"
    }
  }

  override def close(): Unit = scope.close()

  private def measured: String = unit match {
    case "" => ""
    case "m" => if (stored(0) <= 0f) "  = nothing there" else s"  = ${NumberText.short(factor / stored(0))} m"
    case _ => s"  = ${stored.take(Math.min(channels, 3)).map(number => NumberText.short(number * factor)).mkString("  ")} $unit"
  }
}
