package me.kright.prostor.tone

import me.kright.prostor.view.{HdrPicture, Viewpoint}
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanImage}

import scala.collection.immutable.ArraySeq

/** From a resolved [[HdrPicture]] to what a screen shows. */
trait Tone extends AutoCloseable {
  /** After `picture.resolve`, before the picture is shown: what is over all its displays, a glare. By default nothing. The same picture comes again for other
   * screens, as for a png, so it stays as it is.
   *
   * @param screens one for each group of the viewpoint, or one for all */
  def prepare(list: VulkanCommandList, viewpoint: Viewpoint, picture: HdrPicture, screens: ArraySeq[Screen] = Screen.allNeutral): Unit = ()

  /** What one of several displays shows of a picture that is over all of them: a rectangle as large as `shown`, layer by layer. After
   * [[prepare]].
   *
   * @param shown  a target with the layers of the picture, in the `format` of the signal of `screen` or a finer one; none that encodes by itself
   * @param x      of its left edge in the picture, `y` of its top one
   * @param screen the one that `prepare` was given for this display */
  def drawPart(list: VulkanCommandList, picture: HdrPicture, shown: VulkanImage, x: Int, y: Int, screen: Screen = Screen.neutral): Unit

  /** the whole of a picture into an image of its size */
  final def draw(list: VulkanCommandList, picture: HdrPicture, shown: VulkanImage, screen: Screen = Screen.neutral): Unit = {
    ShownPasses.requireAlike(picture, shown)
    drawPart(list, picture, shown, x = 0, y = 0, screen)
  }
}
