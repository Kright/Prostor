package me.kright.prostor.engine

import me.kright.prostor.view.DisplayArea
import me.kright.prostor.tone.Screen
import me.kright.prostor.scene.{FrameLight, Scene, SceneDraws, SceneView}
import me.kright.prostor.text.{ScreenText, TextAlign}
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** Numbers of a scene over what each window of an app shows, with a legend.
 *
 * @param begin a work beside the frames */
private[engine] final class WindowView(begin: (() => Unit) => Unit) {
  private val passes = new WindowPasses("view")
  private var isBegun = false
  private var drawn: SceneView | Null = null
  var asked: SceneView | Null = null
  var opacity: Double = 1

  /** between two frames: what [[asked]] needs is made beside them, and what is not needed any more is given back */
  def update(scene: Scene): Unit = {
    val view = asked
    if (view != null) prepare(scene)
    if (view == null && drawn != null) {
      drawn = null
      scene.views.rest()
    }
  }

  /** @return whether views can be drawn by now */
  def prepare(scene: Scene): Boolean = {
    if (!isBegun) {
      isBegun = true
      begin(() => scene.views.prepare(WindowView.targets))
    }
    scene.views.isReady
  }

  /** after all that is of the scene in the picture */
  def draw(list: VulkanCommandList, scene: Scene, draws: SceneDraws, light: FrameLight): Unit = {
    val view = if (scene.views.isReady) asked else null
    if (view != null) scene.views.draw(list, draws, view, light)
    drawn = view
  }

  /** whether [[paint]] has something of the last frame */
  def isDrawn: Boolean = drawn != null

  /** @param area of the window in the picture, `scale` texels of it for one of `shown` */
  def paint(list: VulkanCommandList, scene: Scene, shown: VulkanImage, window: Int, area: DisplayArea, scale: Double, screen: Screen = Screen.neutral): Unit =
    scene.views.paint(list, passes.into(shown, window), area.x, area.y, scale, screen.signal, screen.paperLight, opacity)

  /** what the colours mean, at the foot of the display in the middle */
  def write(text: ScreenText): Unit = {
    val view = drawn
    if (view != null) {
      text.line(view.title, y = 0.93, size = 0.03)
      val stops = view.stops
      var i = 0
      while (i < stops.length) {
        val stop = stops(i)
        if (stop.red + stop.green + stop.blue > 0) {
          val x = 0.5 + 0.08 * (i - 0.5 * (stops.length - 1))
          text.line("■", x - 0.005, y = 0.97, size = 0.045, stop.color, TextAlign.Right)
          text.line(stop.text, x, y = 0.97, size = 0.03, align = TextAlign.Left)
        }
        i += 1
      }
    }
  }
}


private[engine] object WindowView {
  /** of any screen, for a window may come to another one */
  val targets: ArraySeq[VulkanTargetFormats] = ArraySeq.from(VulkanSignal.values).map(_.format).distinct.map(format => VulkanTargetFormats(ArraySeq(format)))
}
