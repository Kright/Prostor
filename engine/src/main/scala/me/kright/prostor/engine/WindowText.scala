package me.kright.prostor.engine

import me.kright.prostor.view.{DisplayArea, Displays}
import me.kright.prostor.tone.Screen
import me.kright.prostor.text.ScreenText
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** The lines of a [[ScreenText]] over what each window of an app shows, on the displays that are in it. */
private[engine] final class WindowText(text: ScreenText) {
  private val passes = new WindowPasses("text")
  /** of the only window, by the displays that look through it */
  private var parts = ArraySeq.empty[DisplayArea]
  private var partsOf = DisplayArea(0, 0, 0, 0)
  private var hiddenPixels = 0

  /** @param shown    encoded for `screen` already
   * @param displays that the app has looked through; null for one in each window */
  def draw(list: VulkanCommandList, shown: VulkanImage, window: Int, windows: Int, displays: Displays | Null, screen: Screen = Screen.neutral): Unit = {
    val pass = passes.into(shown, window)
    if (windows > 1) text.draw(list, pass, 0, 0, pass.width, pass.height, display = window, displays = windows, screen.signal, screen.paperLight)
    else {
      cut(pass.width, pass.height, if (displays == null) 1 else displays.screens.size, if (displays == null) 0 else displays.hiddenPixels)
      var i = 0
      while (i < parts.length) {
        val part = parts(i)
        text.draw(list, pass, part.x, part.y, part.width, part.height, display = i, displays = parts.length, screen.signal, screen.paperLight)
        i += 1
      }
    }
  }

  /** a new list only when it differs, for a frame allocates nothing */
  private def cut(width: Int, height: Int, count: Int, hidden: Int): Unit = {
    if (parts.length != count || hiddenPixels != hidden || partsOf.width != width || partsOf.height != height) {
      partsOf = DisplayArea(0, 0, width, height)
      hiddenPixels = hidden
      parts = partsOf.columns(count, hidden)
    }
  }
}
