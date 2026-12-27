package me.kright.prostor.tone

import me.kright.prostor.view.{HdrPicture, Viewpoint}
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanImage}

import scala.collection.immutable.ArraySeq

/** another tone, with the screens it was told of last */
final class ToldTone(tone: Tone) extends Tone {
  var screens: ArraySeq[Screen] = ArraySeq.empty

  override def prepare(list: VulkanCommandList, viewpoint: Viewpoint, picture: HdrPicture, screens: ArraySeq[Screen]): Unit = {
    this.screens = screens
    tone.prepare(list, viewpoint, picture, screens)
  }

  override def drawPart(list: VulkanCommandList, picture: HdrPicture, shown: VulkanImage, x: Int, y: Int, screen: Screen): Unit =
    tone.drawPart(list, picture, shown, x, y, screen)

  override def close(): Unit = ()
}
