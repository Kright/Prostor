package me.kright.prostor.engine

import me.kright.prostor.glfw.GlfwWindow
import me.kright.prostor.monitors.DeskWindow
import me.kright.prostor.tone.Screen
import me.kright.prostor.vulkan.{VulkanSignal, VulkanWindowSurface}

/** A window of a [[ProstorApp]], or in a run without windows the size of one.
 *
 * @param window  null for one that is not there
 * @param surface null for one that is not there or that nobody sees: what is drawn for it is shown nowhere */
final class AppWindow private[engine] (val window: GlfwWindow | Null, val surface: VulkanWindowSurface | Null, title: String, startWidth: Int, startHeight: Int) {
  /** where it is on the monitors; null as the window */
  val desk: DeskWindow | Null = if (window == null) null else new DeskWindow(window)
  /** what its images are for */
  private var signal = VulkanSignal.Srgb8
  /** hidden till its first frame, which is drawn for it all the same: a window without a picture is white, and answers nobody */
  private var isAwaited = window != null && window.isHidden
  private var described = Screen.neutral
  private var sent = described

  /** The monitor it is on, by the name `AppSettings.screens` has it under; the title of the window where there is none. */
  def display: String = {
    val name = if (desk == null) null else desk.desk.ownName
    if (name == null) title else name
  }

  /** Of that monitor, the highest one if it varies; 0 where nobody knows. A rate that the user changes is heard when the window moves next. */
  def refreshHz: Int = {
    val monitor = if (desk == null) null else desk.desk.own
    if (monitor == null) 0 else monitor.refreshHz
  }

  /** What this frame is drawn for: the screen of its [[display]] in the settings, with the signal the window has. That is sRGB where it does not have what is
   * asked for, and [[refusal]] tells why. */
  def shownOn: Screen = sent

  /** null while the window has images for the signal that is asked for */
  def refusal: String | Null = if (surface == null) null else surface.refusal

  def width: Int = if (window == null) startWidth else window.width

  def height: Int = if (window == null) startHeight else window.height

  /** The user wants it gone. Unless the program says [[keepOpen]] in this turn, the next [[ProstorApp.nextFrame]] ends the loop, if it is the
   * first window, or hides it. */
  def isCloseAsked: Boolean = window != null && window.isCloseAsked

  def keepOpen(): Unit = if (window != null) window.keepOpen()

  /** Waits for the display `timeoutNs` at most.
   *
   * @return whether what is shown there next may be seen */
  private[engine] def acquire(settings: AppSettings, timeoutNs: Long): Boolean = {
    if (surface != null) {
      // one it does not have is asked for too: the next swapchain may have it
      val asked = settings.screen(display).signal
      surface.asked = if (surface.offers(asked)) signal else asked
    }
    val isOpen = window == null || (!window.isMinimized && (isAwaited || !window.isHidden))
    val isSeen = isOpen && (surface == null || surface.acquire(settings.vsync, timeoutNs))
    if (surface != null && surface.swapchain != null) signal = surface.signal
    describe(settings)
    if (surface != null) surface.tellLight(sent.peak, sent.black)
    isSeen
  }

  /** There is a picture for it: from the first on it is on the desktop. */
  private[engine] def appear(): Unit = if (isAwaited && window != null) {
    isAwaited = false
    window.show()
  }

  /** what it can be sent of what `settings` ask for */
  private[engine] def signalBy(settings: AppSettings): VulkanSignal = {
    val asked = settings.screen(display).signal
    if (surface == null || surface.offers(asked)) asked else VulkanSignal.Srgb8
  }

  private[engine] def screenBy(settings: AppSettings): Screen = settings.screen(display).sent(signalBy(settings))

  /** whether its images are for what `settings` ask for */
  private[engine] def isSentBy(settings: AppSettings): Boolean = signalBy(settings) == signal

  /** its images are for these from here on */
  private[engine] def goOver(settings: AppSettings): Unit = {
    signal = signalBy(settings)
    describe(settings)
  }

  private def describe(settings: AppSettings): Unit = {
    val screen = settings.screen(display)
    if ((screen ne described) || sent.signal != signal) {
      described = screen
      sent = screen.sent(signal)
    }
  }
}
