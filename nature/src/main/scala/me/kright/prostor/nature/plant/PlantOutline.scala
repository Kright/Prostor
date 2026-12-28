package me.kright.prostor.nature.plant

import java.awt.image.BufferedImage

/** A hexagon around a painted twig, for two thirds of its square are empty, and the card looks at each pixel of them. Its first and its last corner lie on the middle of the square, where a twig is folded.
 *
 * @param end share of the way from the root to the far side of the square, where the last corner is */
private[nature] final class PlantOutline(val left: PlantEdge, val right: PlantEdge, val end: Double)


private[nature] object PlantOutline {
  private inline val rows = 64
  private inline val steps = 16
  /** shares of the square: smaller mips are wider than the leaf */
  private inline val margin = 0.02
  private inline val least = 0.06

  /** the smallest around what is painted in a cell of a [[PlantAtlas]], its root at the upper side */
  def of(colors: BufferedImage, column: Int, row: Int): PlantOutline = {
    val (left, right) = (new Array[Double](rows), new Array[Double](rows))
    for (y <- 0 until PlantAtlas.cell; x <- 0 until PlantAtlas.cell if (colors.getRGB(column * PlantAtlas.cell + x, row * PlantAtlas.cell + y) >>> 24) > 40) {
      val aside = (x + 0.5) / PlantAtlas.cell - 0.5
      val side = if (aside < 0) left else right
      val at = y * rows / PlantAtlas.cell
      side(at) = Math.max(side(at), Math.min(Math.abs(aside) + margin, 0.5))
    }
    val last = (0 until rows).findLast(i => left(i) > 0 || right(i) > 0).getOrElse(rows - 1)
    val ends = Array(0.03, 0.06, 0.12, 1.0).map(more => Math.min((last + 1.0) / rows + more, 1.0))
    ends.map(end => new PlantOutline(around(left, end), around(right, end), end)).minBy(it => it.left.area(it.end) + it.right.area(it.end))
  }

  /** @param wide of each row, from the middle */
  private def around(wide: Array[Double], end: Double): PlantEdge = {
    var best = new PlantEdge(0.5, 0, 0.5, end)
    for (i <- 0 until steps; j <- i + 1 to steps; m <- 1 to steps; n <- 1 to steps) {
      val edge = new PlantEdge(0.5 * m / steps, end * i / steps, 0.5 * n / steps, end * j / steps)
      if (edge.area(end) < best.area(end) && wide.indices.forall(row => wide(row) == 0 || edge.width((row + 0.5) / rows, end) >= wide(row))) best = edge
    }
    best
  }
}
