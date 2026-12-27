package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange

import java.lang.foreign.Arena

/**
 * A normal map: `scale` multiplies x and y, normals are averaged and normalised, x and y stay in red and green as `2 × value − 1`.
 * `variance` is filled on the way.
 */
final class NormalMips(pixels: Pixels, scale: Double)(using Arena) extends MipSource {
  require(scale.isFinite, s"the scale of normals is $scale")

  val variance: NormalVariance = NormalVariance.allocate(pixels.width, pixels.height)

  private val texels = new Array[Int](pixels.width)
  private val lengths = new Array[Float](pixels.width)

  def width: Int = pixels.width

  def height: Int = pixels.height

  def read(y: Int, row: Array[Float]): Unit = {
    pixels.readRow(y, texels)
    val slopeScale = scale.toFloat
    for (i <- FastRange(width)) {
      val texel = texels(i)
      val x = component(Pixels.red(texel)) * slopeScale
      val y = component(Pixels.green(texel)) * slopeScale
      val z = component(Pixels.blue(texel))
      val length = Math.sqrt(x * x + y * y + z * z).toFloat
      val perLength = if (length > 0f) 1f / length else 0f
      row(4 * i) = x * perLength
      row(4 * i + 1) = y * perLength
      row(4 * i + 2) = z * perLength
    }
  }

  def write(means: Array[Float], levelIndex: Int, level: Pixels, y: Int): Unit = {
    for (i <- FastRange(level.width)) {
      val x = means(4 * i)
      val y = means(4 * i + 1)
      val z = means(4 * i + 2)
      val length = Math.sqrt(x * x + y * y + z * z).toFloat
      val perLength = if (length > 0f) 1f / length else 0f
      lengths(i) = length
      texels(i) = Pixels.pack(r = byte(x * perLength), g = byte(y * perLength), b = 0, a = 255)
    }
    level.writeRow(y, texels)
    variance.write(lengths, levelIndex, y)
  }

  private inline def component(byte: Int): Float = byte / 127.5f - 1f

  private inline def byte(component: Float): Int = Pixels.toByte(component * 0.5f + 0.5f)
}
