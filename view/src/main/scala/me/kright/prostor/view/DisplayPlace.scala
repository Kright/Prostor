package me.kright.prostor.view

/** Where a point of the world is seen, as a line of text takes it. Outside of 0 to 1 it is beside the display.
 *
 * @param display from the left, 0 for the first
 * @param x       a share of its width, from the left
 * @param y       a share of its height, from the top */
final case class DisplayPlace(display: Int, x: Double, y: Double) derives CanEqual {
  def isShown: Boolean = beside == 0

  /** how far out, in shares */
  private[view] def beside: Double = Math.max(Math.max(-x, x - 1), Math.max(Math.max(-y, y - 1), 0))
}


object DisplayPlace {
  given CanEqual[DisplayPlace | Null, Null] = CanEqual.derived
}
