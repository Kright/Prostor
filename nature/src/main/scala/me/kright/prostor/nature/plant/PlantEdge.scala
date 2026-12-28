package me.kright.prostor.nature.plant

/** Two corners on one side of a [[PlantOutline]]: how far from the middle, and how far from the root; shares of the square. */
private[nature] final class PlantEdge(val nearWide: Double, val nearAt: Double, val farWide: Double, val farAt: Double) {
  def area(end: Double): Double = 0.5 * (nearWide * farAt + farWide * (end - nearAt))

  def width(at: Double, end: Double): Double =
    if (at < nearAt) nearWide * at / nearAt
    else if (at < farAt) nearWide + (farWide - nearWide) * (at - nearAt) / (farAt - nearAt)
    else if (at < end) farWide * (end - at) / (end - farAt)
    else 0
}
