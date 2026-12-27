package me.kright.prostor.view

/** As in a page of HTML: shares from 0 to 1 in sRGB, the white of the screen is 1. */
final class LineColor private(val rgba: Int) extends AnyVal {
  /** @param share 0 is not seen */
  def withOpacity(share: Double): LineColor = new LineColor(rgba & 0xffffff | LineColor.byte(share) << 24)
}


object LineColor {
  val white: LineColor = LineColor(1, 1, 1)
  val black: LineColor = LineColor(0, 0, 0)
  val red: LineColor = LineColor(1, 0.1, 0.1)
  val green: LineColor = LineColor(0.1, 0.9, 0.1)
  val blue: LineColor = LineColor(0.2, 0.4, 1)
  val yellow: LineColor = LineColor(1, 0.9, 0)

  given CanEqual[LineColor, LineColor] = CanEqual.derived

  def apply(r: Double, g: Double, b: Double, opacity: Double = 1): LineColor =
    new LineColor(byte(r) | byte(g) << 8 | byte(b) << 16 | byte(opacity) << 24)

  private def byte(share: Double): Int = Math.round(255 * Math.clamp(share, 0.0, 1.0)).toInt
}
