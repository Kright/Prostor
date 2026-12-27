package me.kright.prostor.engine.panel

import imgui.ImGui
import me.kright.prostor.engine.{AppWindow, ProstorApp, given}
import me.kright.prostor.tone.Screen
import me.kright.prostor.vulkan.VulkanSignal

import scala.collection.immutable.ArraySeq

/** The screen that a window is on, set by hand, and the pattern of a menu: signals the window has images for, and the numbers of a [[Screen]]. `ScreenChart` of
 * `prostor-tone` is the picture to set them by. */
final class ScreenPanel(app: ProstorApp, window: AppWindow) {
  private val slid = new Array[Float](1)

  /** inside a window of ImGui, between `nextFrame` and `draw` */
  def draw(): Unit = {
    ImGui.text(window.display)
    for (signal <- offered) {
      if (ImGui.radioButton(ScreenPanel.nameOf(signal), window.shownOn.signal == signal)) change(app.settings.screen(window.display).sent(signal))
      ImGui.sameLine()
    }
    ImGui.newLine()

    val screen = app.settings.screen(window.display)
    if (screen.signal.isHdr) {
      slider("paper white, cd/m²", screen.white, 80, 500)(white => withLight(screen, white, Math.max(screen.peak, white)))
      slider("peak brightness, cd/m²", screen.peak, 80, 2000)(peak => withLight(screen, Math.min(screen.white, peak), peak))
    } else {
      slider("white level, of the peak", screen.white / screen.peak, 0.3, 3)(share => withLight(screen, screen.peak * share, screen.peak))
    }
    slider("black level, of white", screen.black / screen.white, 0, 0.01)(share => screen.copy(black = screen.white * share))
    slider("gamma", screen.gamma, 0.5, 2)(gamma => screen.copy(gamma = gamma))
    slider("saturation", screen.saturation, 0, 1)(saturation => screen.copy(saturation = saturation))
    slider("red", screen.red, 0.5, 1)(red => screen.copy(red = red))
    slider("green", screen.green, 0.5, 1)(green => screen.copy(green = green))
    slider("blue", screen.blue, 0.5, 1)(blue => screen.copy(blue = blue))
    if (ImGui.button("reset")) change(Screen.neutral.sent(screen.signal))

    val refusal = window.refusal
    if (refusal != null) ImGui.textWrapped(refusal)
  }

  private def change(screen: Screen): Unit = app.settings = app.settings.withScreen(window.display, screen)

  /** a run without a window has images for each */
  private def offered: ArraySeq[VulkanSignal] = {
    val surface = window.surface
    if (surface == null) ScreenPanel.all else surface.offered
  }

  /** the black goes with the white, for it is bound to it */
  private def withLight(screen: Screen, white: Double, peak: Double): Screen =
    screen.copy(white = white, peak = peak, black = screen.black / screen.white * white)

  private def slider(name: String, value: Double, least: Double, greatest: Double)(changed: Double => Screen): Unit = {
    slid(0) = value.toFloat
    if (ImGui.sliderFloat(name, slid, least.toFloat, greatest.toFloat)) change(changed(Math.clamp(slid(0).toDouble, least, greatest)))
  }
}


private object ScreenPanel {
  private val all = VulkanSignal.values.to(ArraySeq)

  private def nameOf(signal: VulkanSignal): String = signal match {
    case VulkanSignal.Srgb8 => "SDR, 8 bit"
    case VulkanSignal.Srgb10 => "SDR, 10 bit"
    case VulkanSignal.Hdr10 => "HDR10"
    case VulkanSignal.ScRgb => "HDR, scRGB"
  }
}
