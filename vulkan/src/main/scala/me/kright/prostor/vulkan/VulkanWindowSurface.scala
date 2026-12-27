package me.kright.prostor.vulkan

import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.KHRSurface.{VK_ERROR_SURFACE_LOST_KHR, VK_PRESENT_MODE_FIFO_KHR}
import org.lwjgl.vulkan.VkSurfaceCapabilitiesKHR

import scala.collection.immutable.ArraySeq

/** Shows pictures in a window for all its life: the swapchain is made again for another size, signal or mode, the surface when it is lost. The
 * owner of the queue only. Closed before the window, at once: it waits for the GPU. */
final class VulkanWindowSurface(label: String, val window: VulkanWindow)(using VulkanDevice) extends VulkanResource(label) {
  device.queue.requireOwner()
  if (!device.has(VulkanFeature.Swapchain)) {
    throw new VulkanException(s"$label: $device shows nothing in windows, ask device.has(VulkanFeature.Swapchain) first: " +
      "it needs an instance made with the extensions of a surface")
  }

  requireFree()

  private var currentSurface: VulkanSurface | Null = new VulkanSurface(label, window)
  private var current: VulkanSwapchain | Null = null
  private var granted: VulkanWindowImage | Null = null
  /** of the window when the swapchain was made or found good */
  private var knownWidth = 0
  private var knownHeight = 0
  private var askedSignal = VulkanSignal.Srgb8
  /** cd/m² */
  private var peak, black = 0.0
  window.surface = this
  scope.onClose(window.surface = null)
  scope.onClose(closeSurface())
  made()

  /** null while it is lost */
  def surface: VulkanSurface | Null = currentSurface

  /** null before the first [[acquire]] and while the surface is lost */
  def swapchain: VulkanSwapchain | Null = current

  /** what the images are to hold, from the next [[acquire]] on */
  def asked: VulkanSignal = askedSignal

  /** Between frames, at the cost of a swapchain. Where the window has no images for it they stay `Srgb8`, and [[refusal]] tells why: look at
   * [[signal]] after each [[acquire]] before anything is drawn for the screen. */
  def asked_=(signal: VulkanSignal): Unit = if (signal != askedSignal) {
    askedSignal = signal
    knownWidth = 0
  }

  /** what the image that [[acquire]] has got is to hold */
  def signal: VulkanSignal = {
    val swapchain = current
    if (swapchain == null) VulkanSignal.Srgb8 else swapchain.signal
  }

  /** What the window has images for, as the system told when the last swapchain was made; empty while the surface is lost. */
  def offered: ArraySeq[VulkanSignal] = {
    val surface = currentSurface
    if (surface == null) ArraySeq.empty else surface.formats.map(_.signal)
  }

  /** whether `signal` is among [[offered]]; true for each while the surface is lost and nobody knows */
  def offers(signal: VulkanSignal): Boolean = {
    val surface = currentSurface
    var i = 0
    while (surface != null && i < surface.formats.length && surface.formats(i).signal != signal) i += 1
    surface == null || i < surface.formats.length
  }

  /** null while the window has images for what is [[asked]], or the surface is lost and nobody knows */
  def refusal: String | Null = {
    if (offers(askedSignal)) null
    else s"$label: no $askedSignal in this window, $device offers ${offered.mkString(", ")}"
  }

  /** What a display of HDR hears of the pictures, where the device has [[VulkanFeature.HdrMetadata]]. Every frame if it is easier: the same
   * numbers go nowhere.
   *
   * @param peak  cd/m² of the brightest pixel there may be, that of the screen
   * @param black cd/m² of the darkest */
  def tellLight(peak: Double, black: Double): Unit = if (peak != this.peak || black != this.black) {
    inlineRequire(black >= 0 && black < peak && peak <= 10_000)(s"$label: a picture from $black to $peak cd/m2")
    this.peak = peak
    this.black = black
    tellLight()
  }

  /** What the last [[acquire]] has got and no submit has shown yet, else null. A list first writes all of it, by `show`: nothing is in it
   * before. */
  def image: VulkanImageView | Null = {
    val got = held
    if (got == null) null else got.image.whole
  }

  private[vulkan] def held: VulkanWindowImage | Null = {
    val got = granted
    if (got != null && got.isHeld) got else null
  }

  /** Before the input is read: waits until the display lets an image go. An image that no submit has shown is held on.
   *
   * @param vsync     by the display; without it frames may be torn
   * @param timeoutNs 0 for a window others do not wait for
   * @return whether there is an image to show in. No: the window has no area, the display did not let one go in time, the surface was
   *         lost, the size changed twice within the call; `list.show` does nothing then, and the next call tries again */
  def acquire(vsync: Boolean = true, timeoutNs: Long = 100_000_000L): Boolean = {
    device.queue.requireOwner()
    inlineRequire(!isClosed)(s"$label is closed")
    // -1 is for ever in Vulkan
    inlineRequire(timeoutNs >= 0)(s"$label: a timeout of $timeoutNs ns")
    granted = null
    if (window.width == 0 || window.height == 0) return false

    granted = try {
      val deadline = System.nanoTime() + timeoutNs
      follow(vsync)
      val got = take(timeoutNs)
      val swapchain = current
      // Mesa tells of another size only when an image is asked for. Once more and not until it is well: the size may change at every turn
      if (swapchain == null || swapchain.state != VulkanSwapchainState.OutOfDate) got
      else {
        follow(vsync)
        take(Math.max(0L, deadline - System.nanoTime()))
      }
    } catch {
      case e: VulkanException if e.result == VK_ERROR_SURFACE_LOST_KHR =>
        loseSurface()
        null
    }
    granted != null
  }

  override def close(): Unit = {
    device.queue.requireOwner()
    if (!isClosed) {
      device.queue.waitIdle()
      closeNow()
    }
  }

  override def allocatedBytes: Long = 0L

  override def shape: String = s"a window of ${window.width}x${window.height}"

  private def requireFree(): Unit = {
    val shown = window.surface
    if (shown != null) throw new IllegalStateException(s"$label: ${shown.label} shows in this window already, and a window has one surface at a time")
  }

  private def take(timeoutNs: Long): VulkanWindowImage | Null = {
    val swapchain = current
    if (swapchain == null) null else swapchain.acquire(timeoutNs)
  }

  /** a swapchain that fits the window, unless there is one with a taken image: that one is shown first */
  private def follow(vsync: Boolean): Unit = {
    val before = current
    if (before != null && before.taken != null) return
    if (before != null && before.state == VulkanSwapchainState.SurfaceLost) loseSurface()

    var surface = currentSurface
    if (surface == null) {
      surface = new VulkanSurface(label, window)
      currentSurface = surface
    }
    val mode = if (vsync) VK_PRESENT_MODE_FIFO_KHR else surface.unsyncedMode
    val swapchain = current
    val isGood = swapchain != null && swapchain.state == VulkanSwapchainState.Good && swapchain.mode == mode &&
      knownWidth == window.width && knownHeight == window.height
    if (!isGood) remake(surface, mode)
  }

  /** asks the surface for its size, which events may be late to tell, and for its signals; a driver may call a good swapchain suboptimal for ever, so one
   * of the same size stays */
  private def remake(surface: VulkanSurface, mode: Int): Unit = {
    val stack = MemoryStack.stackPush()
    try {
      val can = VkSurfaceCapabilitiesKHR.malloc(stack)
      surface.readCapabilities(can)
      // Wayland leaves the size to the swapchain
      val isOurs = can.currentExtent().width() == -1
      val width = if (isOurs) Math.clamp(window.width.toLong, can.minImageExtent().width(), can.maxImageExtent().width()) else can.currentExtent().width()
      val height = if (isOurs) Math.clamp(window.height.toLong, can.minImageExtent().height(), can.maxImageExtent().height()) else can.currentExtent().height()
      surface.readFormats()
      val (signal, format) = surface.formats.find(_.signal == askedSignal).getOrElse(surface.formats.head)
      knownWidth = window.width
      knownHeight = window.height

      val before = current
      if (before != null && before.fits(width, height, signal, mode)) before.approve()
      else {
        if (before != null) device.queue.waitIdle()
        current = null
        try if (width > 0 && height > 0) current = new VulkanSwapchain(surface, can, width, height, signal, format, mode, before)
        finally if (before != null) before.close()
        tellLight()
      }
    } finally stack.close()
  }

  private def tellLight(): Unit = {
    val swapchain = current
    if (swapchain != null && peak > 0) swapchain.tellLight(peak, black)
  }

  /** the next [[follow]] makes another */
  private def loseSurface(): Unit = {
    device.queue.waitIdle()
    closeSurface()
  }

  private def closeSurface(): Unit = {
    val swapchain = current
    val surface = currentSurface
    current = null
    currentSurface = null
    if (swapchain != null) swapchain.close()
    if (surface != null) surface.close()
  }
}
