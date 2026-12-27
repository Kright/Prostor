package me.kright.prostor.stars

import me.kright.arrayview.ArrayView2dFlat
import me.kright.prostor.sky.MoonMap

import javax.imageio.ImageIO
import scala.util.Using

/** The side of the moon that we see, as the wide camera of the Lunar Reconnaissance Orbiter measured it in green light. */
object MoonFace {
  /** as bright as the white of the picture, which holds the square root, for an eye tells steps of the dark better */
  private[stars] val white = 3.6

  /** Read anew at each call. */
  def load(): MoonMap = {
    val file = MoonFace.getClass.getResourceAsStream("moon.png")
    if (file == null) throw new IllegalStateException("moon.png is not beside the classes of prostor-stars")
    val texels = Using.resource(file)(ImageIO.read(_).nn.getRaster.nn)
    val brightness = ArrayView2dFlat[Float](texels.getHeight, texels.getWidth)
    for (row <- 0 until brightness.shape0; column <- 0 until brightness.shape1) {
      val root = texels.getSample(column, row, 0) / 255.0
      brightness(row, column) = (white * root * root).toFloat
    }
    MoonMap(brightness)
  }
}
