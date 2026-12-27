package me.kright.prostor.text

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** displays side by side in one image, black, with text over them */
final class TextTestScreen(width: Int, val height: Int, displays: Int = 1, format: VulkanFormat = VulkanFormat.Rgba8, font: TextFont = TextFont.inter())
                          (using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val glsl = scope(new ShadercCompiler)
  private val image = scope(new VulkanImage(VulkanImageInfo("test/screen", format, width * displays, height, target = true)))
  private val cleared = new VulkanRenderPass("cleared", ArraySeq(VulkanAttachment(image.whole, VulkanLoad.Clear(0f, 0f, 0f, 1f))))
  private val over = new VulkanRenderPass("text", ArraySeq(VulkanAttachment(image.whole, VulkanLoad.Keep)))
  val told: ArrayBuffer[String] = ArrayBuffer[String]()
  val text: ScreenText = scope(new ScreenText(glsl, font, told += _))
  text.prepare(ArraySeq(over.targets))

  def record(list: VulkanCommandList, signal: VulkanSignal = VulkanSignal.Srgb8, paper: Double = 1): Unit = {
    list.render(cleared)(_ => ())
    for (i <- FastRange(displays)) text.draw(list, over, x = i * width, y = 0, width, height, display = i, displays, signal, paper)
  }

  /** what is seen of `lines`, and nothing of those before them */
  def shown(signal: VulkanSignal = VulkanSignal.Srgb8, paper: Double = 1)(lines: ScreenText => Unit)(using device: VulkanDevice): VulkanTestPixels = {
    text.clear()
    lines(text)
    device.queue.run("test/text")(record(_, signal, paper))
    VulkanTestPixels.of(image.whole)
  }

  override def close(): Unit = scope.close()
}


object TextTestScreen {
  extension (pixels: VulkanTestPixels) {
    def isLit(x: Int, y: Int): Boolean = pixels.rgba(x, y).take(3).exists(_ > 40)

    /** the first and the last column, and the first and the last row, with a letter in it */
    def lit: (left: Int, right: Int, top: Int, bottom: Int) = {
      val places = pixels.all.filter((x, y) => pixels.isLit(x, y)).toSeq
      (left = places.map(_.x).min, right = places.map(_.x).max, top = places.map(_.y).min, bottom = places.map(_.y).max)
    }
  }
}
