package me.kright.prostor.inspector

import imgui.ImGui
import me.kright.prostor.imgui.ImGuiTexture
import me.kright.prostor.vulkan.*

/** Any image of the device as it is at one moment of a frame, for a panel of the program. While the panel is closed it does nothing and
 * holds nothing on the card but its program. The owner of the queue.
 *
 * @param scaleOf what cd/m² are multiplied by in the texels of an image; 0 when it holds something else */
final class FrameImage(compiler: ShaderCompiler, scaleOf: VulkanImage => Double = _ => 0.0)(using device: VulkanDevice) extends AutoCloseable {
  private[inspector] val look: ImageLook = new ImageLook(scaleOf)

  /** of what the texels hold */
  def numberRange: ImageRange = look.numbers

  def luminanceRange: ImageRange = look.luminance

  /** of a depth, by the logarithm */
  def distanceRange: ImageRange = look.distance

  private val chooser = new ImageChooser(device)
  // of ImGui
  private val mip, layer = new Array[Int](1)
  private var isRaw = false

  private val target = new ImageTarget(FrameImage.label)
  private var painter: ImagePainter | Null = null
  private var texel: ImageTexel | Null = null
  private[inspector] var width, height = 1
  private var isAsked = false
  private var askedNs = 0L
  /** the last submit before the last picture: until the next one the panels with it are not drawn yet, however long that takes */
  private var paintedAfter = 0L
  private var fault: String | Null = null

  /** the last made of this label, now and after a resize; the first mip of the first layer
   *
   * @param isRaw the numbers of the texels and not cd/m² or metres */
  def choose(label: String, mip: Int = 0, layer: Int = 0, isRaw: Boolean = false): Unit = {
    chooser.choose(label)
    this.mip(0) = mip
    this.layer(0) = layer
    this.isRaw = isRaw
  }

  /** this one and not another of its label */
  private[inspector] def choose(image: VulkanImage, mip: Int, layer: Int): Unit = {
    chooser.choose(image)
    this.mip(0) = mip
    this.layer(0) = layer
  }

  /** between `ImGui.begin` and `ImGui.end`; the picture is there after the next [[record]] */
  def draw(): Unit = {
    chooser.draw()
    drawChosen()
  }

  /** without the choice of another one */
  private[inspector] def drawChosen(): Unit = {
    val image = chooser.image
    if (image != null) drawSettings(image)

    fit(image)
    val view = target.fit(width, height)
    ImGui.image(ImGuiTexture.of(view), width.toFloat, height.toFloat, 0f, 0f, width.toFloat / view.width, height.toFloat / view.height)
    if (image != null) {
      drawTexel(image)
      val note = FrameImage.noteOf(image)
      if (note.nonEmpty) ImGui.textUnformatted(note)
    }
    val why = fault
    if (why != null) ImGui.textUnformatted(why)
    isAsked = true
    askedNs = System.nanoTime()
  }

  /** The image as this list has it so far, before the list draws the panels. Of several calls in a frame the first counts; without a
   * [[draw]] before it there is nothing to do. */
  def record(list: VulkanCommandList): Unit = {
    if (isAsked) {
      isAsked = false
      paintedAfter = device.queue.timeline.last
      fault = paint(list, painterNow())
    } else if (device.queue.timeline.last > paintedAfter && System.nanoTime() - askedNs > FrameImage.keptNs) rest()
  }

  /** gives its images back; the next [[draw]] makes them again */
  private[inspector] def rest(): Unit = {
    isAsked = false
    closeUnused(since = Long.MaxValue)
    target.close()
    val texel = this.texel
    if (texel != null) texel.close()
    this.texel = null
  }

  /** of the painter, which may not be made yet */
  private[inspector] def closeUnused(since: Long): Unit = {
    val painter = this.painter
    if (painter != null) painter.closeUnused(since)
  }

  override def close(): Unit = {
    rest()
    val painter = this.painter
    if (painter != null) painter.close()
    this.painter = null
  }

  /** @return why there is nothing to see; null if there is */
  private def paint(list: VulkanCommandList, painter: ImagePainter): String | Null = {
    val pass = target.pass.nn
    val image = chooser.image
    painter.closeUnused(since = System.nanoTime() - FrameImage.keptNs)
    var why: String | Null = if (image == null) "there is no image of this label now" else null
    if (image != null) {
      clamp(image)
      why = if (image eq target.image) "it is the picture below"
      else painter.paint(list, pass, 0, 0, pass.width, pass.height, image, look.pushOf(image, mip(0), layer(0), 0, 0, width, height, isRaw))
      val texel = this.texel
      if (why == null && texel != null) texel.record(list, image, mip(0), layer(0), look, isRaw)
    }
    if (why != null) list.render(pass)(_ => ())
    why
  }

  /** that under the mouse, right after the picture */
  private def drawTexel(image: VulkanImage): Unit = {
    var texel = this.texel
    if (ImGui.isItemHovered) {
      if (texel == null) {
        texel = new ImageTexel(painterNow())
        this.texel = texel
      }
      val (wide, high) = (image.info.widthAt(mip(0)), image.info.heightAt(mip(0)))
      texel.ask(
        x = Math.clamp(((ImGui.getMousePosX - ImGui.getItemRectMinX) / width * wide).toInt, 0, wide - 1),
        y = Math.clamp(((ImGui.getMousePosY - ImGui.getItemRectMinY) / height * high).toInt, 0, high - 1))
    }
    if (texel != null) texel.poll()
    ImGui.textUnformatted(if (texel == null || texel.text.isEmpty) "the mouse over the picture shows what a texel holds" else texel.text)
  }

  private def drawSettings(image: VulkanImage): Unit = {
    ImGui.textUnformatted(chooser.shape)
    clamp(image)
    if (image.info.mipLevels > 1) ImGui.sliderInt("mip", mip, 0, image.info.mipLevels - 1)
    if (image.arrayLayers > 1) ImGui.sliderInt("layer", layer, 0, image.arrayLayers - 1)

    val range = look.rangeOf(image, isRaw)
    range.draw()
    if (isRaw || (range ne numberRange)) {
      ImGui.sameLine()
      if (ImGui.checkbox("raw", isRaw)) isRaw = !isRaw
    }
    if (range eq distanceRange) ImGui.dragFloat("near plane, m", look.near, 0.001f, 1e-3f, 10f, "%.3f")
  }

  private def clamp(image: VulkanImage): Unit = {
    mip(0) = Math.clamp(mip(0), 0, image.info.mipLevels - 1)
    layer(0) = Math.clamp(layer(0), 0, image.arrayLayers - 1)
  }

  /** as large as the panel has room for, in the proportions of the image */
  private def fit(image: VulkanImage | Null): Unit = {
    val wide = Math.max(ImGui.getContentRegionAvailX, 1f)
    val high = Math.max(ImGui.getContentRegionAvailY - 3f * ImGui.getTextLineHeightWithSpacing, 64f)
    val aspect = if (image == null) 16f / 9f else image.info.width.toFloat / image.info.height
    width = Math.max(Math.min(wide, high * aspect).toInt, 1)
    height = Math.max((width / aspect).toInt, 1)
  }

  /** compiles at the first look */
  private[inspector] def painterNow(): ImagePainter = {
    val last = painter
    if (last != null) return last
    val made = new ImagePainter(compiler)
    painter = made
    made
  }
}


object FrameImage {
  private[inspector] val label = "inspector/image"

  /** Images stay so long after the last look: a frame that draws the panels may still ask for them. */
  private inline val keptNs = 1_000_000_000L

  /** what is not said by the shape */
  private def noteOf(image: VulkanImage): String =
    if (image.info.samples == 1) "" else if (!image.info.format.depth) "a pixel is the mean of its samples"
    else if (image.device.has(VulkanFeature.DepthResolveMinMax)) "a pixel is the farthest of its samples"
    else "a pixel is the first of its samples"
}
