package me.kright.prostor.tone

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.HdrPicture
import me.kright.prostor.vulkan.*

import java.lang.Float.{float16ToFloat, floatToFloat16}
import java.lang.foreign.ValueLayout
import scala.collection.immutable.ArraySeq

/** Pictures without a scene: a colour is given for each pixel, 1 being the white of the screen. */
object PaintedPictures {
  /** a target like the picture */
  def shownOf(scope: CloseableScope, picture: HdrPicture, format: VulkanFormat = VulkanFormat.Rgba8)(using VulkanDevice): VulkanImage = {
    val layers = if (picture.layers == 1) 0 else picture.layers
    scope(new VulkanImage(VulkanImageInfo("shown", format, picture.width, picture.height, layers = layers, target = true)))
  }

  /** a picture of one sample a pixel that holds `colors` row after row */
  def pictureOf(scope: CloseableScope, width: Int, layers: ArraySeq[Seq[Double]]*)(using VulkanDevice): HdrPicture = {
    val picture = scope(new HdrPicture("test", width, layers(0).size / width, layers.size, samples = 1))
    for ((colors, layer) <- layers.zipWithIndex) paint(picture, layer)((x, y) => colors(y * width + x))
    picture
  }

  def paint(picture: HdrPicture, layer: Int = 0)(color: (Int, Int) => Seq[Double])(using device: VulkanDevice): Unit = {
    device.uploads.writeImage(picture.color, layer = layer) { texels =>
      for (y <- 0 until picture.height; x <- 0 until picture.width; (light, channel) <- color(x, y).zipWithIndex) {
        texels.setAtIndex(ValueLayout.JAVA_SHORT, (y * picture.width + x) * 4L + channel, floatToFloat16((light / 64).toFloat))
      }
    }
  }

  /** what [[paint]] has made of a light: a half */
  def stored(light: Double): Double = float16ToFloat(floatToFloat16((light / 64).toFloat)) * 64.0

  def grey(light: Double): Seq[Double] = Seq.fill(3)(light)

  /** four numbers a texel, row after row, of an `Rgba32Float` */
  def floatsOf(view: VulkanImageView)(using device: VulkanDevice): Array[Float] = {
    val readback = new VulkanReadback("test/floats", view.bytes)
    try {
      device.queue.run("test/floats")(_.read(view, readback))
      readback.await().toArray(ValueLayout.JAVA_FLOAT)
    } finally readback.close()
  }
}
