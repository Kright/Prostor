package me.kright.prostor.inspector

/** Texels of an image on the CPU, as they are stored.
 *
 * @param channels that mean something
 * @param stored   four a texel, rows from the top */
final class ImageNumbers(val width: Int, val height: Int, val channels: Int, val stored: Array[Float]) {
  require(stored.length == 4 * width * height, s"${stored.length} numbers for $width x $height texels")

  def apply(x: Int, y: Int, channel: Int): Float = stored(4 * (y * width + x) + channel)

  /** with an infinity or no number in one of the [[channels]] */
  def isBroken(x: Int, y: Int): Boolean = isBroken(4 * (y * width + x))

  /** the first such texel, row by row; null if there is none */
  def firstBroken: (x: Int, y: Int) | Null = {
    var texel = 0
    while (texel < width * height && !isBroken(4 * texel)) texel += 1
    if (texel == width * height) null else (x = texel % width, y = texel / width)
  }

  /** without the texels that are broken */
  def spread(channel: Int): NumberSpread = {
    var (least, most, sum, count) = (Double.PositiveInfinity, Double.NegativeInfinity, 0.0, 0)
    var at = 0
    while (at < stored.length) {
      if (!isBroken(at)) {
        val value = stored(at + channel).toDouble
        least = Math.min(least, value)
        most = Math.max(most, value)
        sum += value
        count += 1
      }
      at += 4
    }
    NumberSpread(least, most, sum / count, count)
  }

  /** Four bytes a texel for a display: one channel is grey, two are red and green, and what is broken is magenta.
   *
   * @param shown from what is stored to what is sent to the display, 0 to 1 */
  def painted(shown: Double => Double): Array[Byte] = {
    def byteOf(value: Double): Byte = Math.round(255 * Math.clamp(shown(value), 0.0, 1.0)).toByte

    val bytes = new Array[Byte](stored.length)
    var at = 0
    while (at < stored.length) {
      if (isBroken(at)) {
        bytes(at) = -1
        bytes(at + 2) = -1
      } else {
        bytes(at) = byteOf(stored(at))
        bytes(at + 1) = if (channels == 1) bytes(at) else byteOf(stored(at + 1))
        bytes(at + 2) = if (channels == 1) bytes(at) else if (channels == 2) 0 else byteOf(stored(at + 2))
      }
      bytes(at + 3) = -1
      at += 4
    }
    bytes
  }

  private def isBroken(at: Int): Boolean = {
    var channel = 0
    while (channel < channels && java.lang.Float.isFinite(stored(at + channel))) channel += 1
    channel < channels
  }
}
