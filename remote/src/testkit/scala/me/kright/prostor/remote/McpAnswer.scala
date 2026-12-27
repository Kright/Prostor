package me.kright.prostor.remote

import java.awt.image.BufferedImage
import scala.collection.immutable.ArraySeq

final case class McpAnswer(text: String, pictures: ArraySeq[BufferedImage], isError: Boolean) {
  def picture: BufferedImage = pictures(0)

  /** red, green and blue of a pixel of the first picture */
  def rgb(x: Int, y: Int): (Int, Int, Int) = {
    val color = picture.getRGB(x, y)
    (color >> 16 & 0xff, color >> 8 & 0xff, color & 0xff)
  }
}
