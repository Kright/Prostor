package me.kright.prostor.inspector

import me.kright.prostor.vulkan.*

/** the panel of an image in a picture of its own */
final class FrameImageTestPanel(scale: Double = 0.0, width: Int = 400, height: Int = 400)(using val device: VulkanDevice) extends AutoCloseable {
  val panel: PanelTestScreen = new PanelTestScreen(width, height)(image.draw())
  val image: FrameImage = new FrameImage(panel.screen.glsl, _ => scale)

  /** what a frame shows whose list is recorded by `body`, which looks at the image too */
  def frame(body: VulkanCommandList => Unit = image.record(_)): FrameImageTestLook = {
    panel.draw(before = body)
    val target = device.lifetimes.live.collectFirst { case found: VulkanImage if found.label == FrameImage.label => found }.get
    FrameImageTestLook(VulkanTestPixels.of(target.whole), image.width, image.height)
  }

  def look(label: String, mip: Int = 0, layer: Int = 0, isRaw: Boolean = false): FrameImageTestLook = {
    image.choose(label, mip, layer, isRaw)
    frame()
  }

  /** the text of the panel after a look */
  def text: String = panel.frame()

  override def close(): Unit = {
    image.close()
    panel.close()
  }
}


final case class FrameImageTestLook(pixels: VulkanTestPixels, width: Int, height: Int) {
  /** @param x from 0 to 1 */
  def at(x: Double, y: Double): Seq[Int] = pixels.rgba((x * width).toInt, (y * height).toInt).take(3)

  def center: Seq[Int] = at(0.5, 0.5)
}
