package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.StructPart.copyInto
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK12.VK_RESOLVE_MODE_NONE
import org.lwjgl.vulkan.VK13.{vkCmdBeginRendering, vkCmdEndRendering}

/** Begins and ends the passes of a list, without allocation. */
private[vulkan] final class VulkanRendering(commands: VkCommandBuffer) extends AutoCloseable {
  private val scope = new CloseableScope
  private val colors = scope(new StructArray[VkRenderingAttachmentInfo, VkRenderingAttachmentInfo.Buffer](VkRenderingAttachmentInfo.calloc(_)))
  private val depth = scope(VkRenderingAttachmentInfo.calloc())
  private val info = scope(VkRenderingInfo.calloc()).sType$Default().layerCount(1)
  private val viewport = scope(VkViewport.calloc(1)).minDepth(0f).maxDepth(1f)
  private val scissor = scope(VkRect2D.calloc(1))
  // made once: LWJGL makes an object at every look at a struct inside a struct
  private val area = scissor.get(0)
  private val offset = area.offset()
  private val extent = area.extent()
  private val clears = scope(VkClearAttachment.calloc(1))
  private val toClear = clears.get(0)
  private val cleared = scope(VkClearRect.calloc(1)).layerCount(1)
  private val whereToClear = cleared.get(0)
  private var left = 0
  private var top = 0
  private var right = 0
  private var bottom = 0
  private val clearColor = scope(VkClearColorValue.calloc())
  private val farthest = scope(VkClearDepthStencilValue.calloc())

  /** Gathers the barriers of its images. What a pass leaves out of its rectangle stays as it was, there or not.
   *
   * @param isWhole the rectangle is all of the pass */
  def take(images: VulkanImageStates, pass: VulkanRenderPass, isWhole: Boolean): Unit = {
    var i = 0
    while (i < pass.colors.length) {
      take(images, pass.colors(i), VulkanImageUse.ColorTarget, isWhole)
      i += 1
    }
    val ofDepth = pass.depth
    if (ofDepth != null) take(images, ofDepth, VulkanImageUse.DepthTarget, isWhole)
  }

  /** the rectangle is in pixels from the top left */
  def begin(pass: VulkanRenderPass, x: Int, y: Int, width: Int, height: Int): Unit = {
    colors.clear()
    var i = 0
    while (i < pass.colors.length) {
      fill(colors.next(), pass.colors(i), VulkanImageUse.ColorTarget)
      i += 1
    }
    val ofDepth = pass.depth
    if (ofDepth != null) fill(depth, ofDepth, VulkanImageUse.DepthTarget)

    left = x
    top = y
    right = x + width
    bottom = y + height
    offset.set(x, y)
    extent.set(width, height)
    area.copyInto(info, VkRenderingInfo.RENDERAREA)
    info
      .viewMask(VulkanRendering.viewMaskOf(pass.targets.layers))
      .pColorAttachments(colors.filled)
      .pDepthAttachment(if (ofDepth == null) null else depth)
    vkCmdBeginRendering(commands, info)

    within(x, y, width, height)
  }

  def contains(x: Int, y: Int, width: Int, height: Int): Boolean =
    width > 0 && height > 0 && x >= left && y >= top && x <= right - width && y <= bottom - height

  /** of the pass that is open */
  def text: String = s"its own ${right - left}x${bottom - top} at ($left, $top)"

  def within(x: Int, y: Int, width: Int, height: Int): Unit = {
    // turned over: y of a shader is up, and row 0 is the top one
    viewport.x(x.toFloat).y((y + height).toFloat).width(width.toFloat).height(-height.toFloat)
    offset.set(x, y)
    extent.set(width, height)
    vkCmdSetViewport(commands, 0, viewport)
    vkCmdSetScissor(commands, 0, scissor)
  }

  /** the rectangle of the last [[within]] */
  def clearDepth(depth: Float): Unit = {
    farthest.depth(depth).copyInto(toClear.aspectMask(VK_IMAGE_ASPECT_DEPTH_BIT), VkClearAttachment.CLEARVALUE + VkClearValue.DEPTHSTENCIL)
    area.copyInto(whereToClear, VkClearRect.RECT)
    vkCmdClearAttachments(commands, clears, cleared)
  }

  def end(): Unit = vkCmdEndRendering(commands)

  override def close(): Unit = scope.close()

  private def take(images: VulkanImageStates, attachment: VulkanAttachment, use: VulkanImageUse, isWhole: Boolean): Unit = {
    images.take(attachment.view, use, loads = attachment.load == VulkanLoad.Keep, drops = !attachment.store && isWhole)
    val resolve = attachment.resolve
    if (resolve != null) images.take(resolve.to, use)
  }

  private def fill(to: VkRenderingAttachmentInfo, attachment: VulkanAttachment, use: VulkanImageUse): Unit = {
    to.sType$Default()
      .imageView(attachment.view.handle)
      .imageLayout(use.layout)
      .loadOp(attachment.load match {
        case VulkanLoad.Keep => VK_ATTACHMENT_LOAD_OP_LOAD
        case VulkanLoad.Discard => VK_ATTACHMENT_LOAD_OP_DONT_CARE
        case VulkanLoad.Clear(red, green, blue, alpha) =>
          clearColor.float32(0, red).float32(1, green).float32(2, blue).float32(3, alpha).copyInto(to, VkRenderingAttachmentInfo.CLEARVALUE + VkClearValue.COLOR)
          VK_ATTACHMENT_LOAD_OP_CLEAR
        case VulkanLoad.ClearDepth(far) =>
          farthest.depth(far).copyInto(to, VkRenderingAttachmentInfo.CLEARVALUE + VkClearValue.DEPTHSTENCIL)
          VK_ATTACHMENT_LOAD_OP_CLEAR
      })
      .storeOp(if (attachment.store) VK_ATTACHMENT_STORE_OP_STORE else VK_ATTACHMENT_STORE_OP_DONT_CARE)

    val resolve = attachment.resolve
    if (resolve == null) to.resolveMode(VK_RESOLVE_MODE_NONE).resolveImageView(VK_NULL_HANDLE).resolveImageLayout(VK_IMAGE_LAYOUT_UNDEFINED)
    else to.resolveMode(resolve.mode).resolveImageView(resolve.to.handle).resolveImageLayout(use.layout)
  }
}


private[vulkan] object VulkanRendering {
  /** a bit a layer; one layer is drawn without multiview, and `gl_ViewIndex` is 0 */
  def viewMaskOf(layers: Int): Int = if (layers == 1) 0 else -1 >>> (32 - layers)
}
