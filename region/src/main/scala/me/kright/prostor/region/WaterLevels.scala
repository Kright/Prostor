package me.kright.prostor.region

import me.kright.gametools.mathutil.FastRange

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Each body of water has a level of its own, whatever lies near it: a pond on a hill is not drawn down by the river under it. They are known for all of a region, for a river goes through many squares of it.
 *
 * @param water   other water than a river does not fall, whatever the roofs beside it make of its heights; canals with less than 60 m between them are one
 * @param surface heights of rivers, lakes and canals without roofs, still with banks in them
 * @param step    metres from one to the next
 * @param isExact the heights are right: a river falls however short it is, and all other water is still */
private[region] final class WaterLevels(water: WaterMask, surface: SparseGrid, step: Double, isExact: Boolean = false) {
  private val blocks = water.blocks
  private val (rows, columns) = (blocks.whole.rows, blocks.whole.columns)
  private val gap = Math.max(1, Math.round(60 / step).toInt)
  /** three times over: what is even */
  private val wide = Math.max(1, Math.round((if (isExact) 25 else 150) / step).toInt)
  /** metres that the level of a water goes on over the land beside it */
  private val far = 450.0
  /** points around those whose [[level]] is wanted */
  val reach: Int = Math.ceil(far / step).toInt + 10

  /** on water alone */
  private val own = new SparseGrid(blocks)
  private val hasCanals = water.has(blocks.whole, WaterMask.canal, isNotOf = WaterMask.sea)
  private val inland: Array[Boolean] = Array.tabulate(blocks.count)(number => water.has(blocks(number), WaterMask.wet, isNotOf = WaterMask.sea))

  /** the number of the body that a point is of, from 1 on */
  private val bodyOf = new SparseGrid(blocks)
  /** points of each by their numbers in the grid */
  private val bodies: ArraySeq[Array[Int]] = allBodies
  for ((body, i) <- bodies.zipWithIndex) fill(body, number = i + 1)
  if (hasCanals && !isExact) lowerPonds()

  /** a fiftieth of all water lies lower; minus infinity if there is none, and of the sea nothing is known here */
  def lowest: Double = {
    val all = mutable.ArrayBuilder.make[Double]
    for (body <- bodies; i <- body) all += own(i / columns, i % columns)
    val levels = all.result()
    java.util.Arrays.sort(levels)
    if (levels.isEmpty) Double.NegativeInfinity else levels((levels.length * 2L / 100).toInt)
  }

  /** How much too high the data have the ground: by what they have too much over canals, whose level is known, up to 400 m from them. Between houses on canals they see roofs alone.
   *
   * @return null if there is no canal near */
  def excess(part: GridPart): HeightGrid | Null = {
    val around = part.wider(3 * wide, blocks.whole)
    if (!hasCanals || !water.has(around, WaterMask.canal, isNotOf = WaterMask.sea)) return null

    inline def even(inline value: (Int, Int) => Double): HeightGrid =
      new HeightGrid(around).fill((row, column) => if (water.isCanal(row, column) && !water.isSea(row, column)) value(row, column) else 0).mean(wide).mean(wide).mean(wide)

    val weights = even((_, _) => 1)
    val sums = even((row, column) => Math.max(0, surface(row, column) - own(row, column)))
    new HeightGrid(part).fill((row, column) => sums(row, column) / Math.max(weights(row, column), 0.02))
  }

  /** That of the nearest water, up to 450 m from it; right where [[reach]] points around are in the part too. */
  def level(part: GridPart, otherwise: HeightGrid): HeightGrid = {
    val source = new Array[Int](part.rows * part.columns)

    def numberOf(row: Int, column: Int): Int = (row - part.firstRow) * part.columns + column - part.firstColumn

    part.foreach((row, column) => source(numberOf(row, column)) = if (water.isWet(row, column)) numberOf(row, column) else -1)

    def distance(row: Int, column: Int, from: Int): Double =
      if (from < 0) Double.PositiveInfinity else Math.hypot(row - part.firstRow - from / part.columns, column - part.firstColumn - from % part.columns)

    // there and back over the grid: each looks at the neighbours that were looked at
    def look(row: Int, column: Int, by: Int): Unit = {
      val i = numberOf(row, column)
      var nearest = distance(row, column, source(i))
      for (k <- FastRange(4)) {
        val (atRow, atColumn) = (row + WaterLevels.rowsBeside(k) * by, column + WaterLevels.columnsBeside(k) * by)
        if (part.contains(atRow, atColumn)) {
          val from = source(numberOf(atRow, atColumn))
          val there = distance(row, column, from)
          if (there < nearest) {
            source(i) = from
            nearest = there
          }
        }
      }
    }

    part.foreach((row, column) => look(row, column, by = 1))
    for (row <- part.endRow - 1 to part.firstRow by -1; column <- part.endColumn - 1 to part.firstColumn by -1) look(row, column, by = -1)
    new HeightGrid(part).fill { (row, column) =>
      val from = source(numberOf(row, column))
      if (distance(row, column, from) <= far / step) own(part.firstRow + from / part.columns, part.firstColumn + from % part.columns) else otherwise(row, column)
    }
  }

  private def allBodies: ArraySeq[Array[Int]] = {
    val found = ArraySeq.newBuilder[Array[Int]]
    var count = 0
    for (row <- FastRange(rows); from <- 0 until columns by GridBlocks.side if inland(blocks.of(row, from)); column <- FastRange(from, Math.min(columns, from + GridBlocks.side)))
      if (water.isInland(row, column) && bodyOf(row, column) == 0) {
        count += 1
        found += bodyFrom(row, column, count)
      }
    found.result()
  }

  private def bodyFrom(firstRow: Int, firstColumn: Int, number: Int): Array[Int] = {
    val body = mutable.ArrayBuffer(firstRow * columns + firstColumn)
    bodyOf(firstRow, firstColumn) = number
    var next = 0
    while (next < body.length) {
      val (row, column) = (body(next) / columns, body(next) % columns)
      val around = if (water.isCanal(row, column)) gap else 1
      GridPart(row, column, 1, 1).wider(around, blocks.whole).foreach { (r, c) =>
        if (water.isInland(r, c) && bodyOf(r, c) == 0 && (Math.abs(r - row) <= 1 && Math.abs(c - column) <= 1 || water.isCanal(r, c))) {
          bodyOf(r, c) = number
          body += r * columns + c
        }
      }
      next += 1
    }
    body.toArray
  }

  /** What falls less than 2.5 m is still, for all we know of heights, and so is a pond, and a lake or canals up to 12 m, for that is roofs and banks; else the level goes along with the fall. */
  private def fill(body: Array[Int], number: Int): Unit = {
    val heights = body.map(i => surface(i / columns, i % columns))
    java.util.Arrays.sort(heights)
    val (north, south) = (body.min / columns, body.max / columns)
    val (west, east) = (body.iterator.map(_ % columns).min, body.iterator.map(_ % columns).max)
    val isRiver = body.count(i => water.isRiver(i / columns, i % columns)) * 2L > body.length
    val fall = heights((heights.length * 95L / 100).toInt) - heights((heights.length * 5L / 100).toInt)
    val isStill = if (isExact) !isRiver || fall < 0.5 else Math.hypot(south - north, east - west) * step < 600 || fall < (if (isRiver) 2.5 else 12)
    // banks and trees stand over it, and little lies under
    if (isStill) for (i <- body) own(i / columns, i % columns) = heights(if (isExact) 0 else heights.length / (if (isRiver) 4 else 10))
    else {
      val box = GridPart(north, west, rows = south - north + 1, columns = east - west + 1)
      blocks.sideBySide(body.iterator.map(i => blocks.of(i / columns, i % columns)).distinct) { place =>
        val block = blocks(place)
        val around = block.wider(3 * wide, box)

        inline def even(inline value: (Int, Int) => Double): HeightGrid =
          new HeightGrid(around).fill((row, column) => if (bodyOf(row, column) == number) value(row, column) else 0).mean(wide).mean(wide).mean(wide)

        val (weights, sums) = (even((_, _) => 1), even(surface(_, _)))
        block.foreach((row, column) => if (bodyOf(row, column) == number) own(row, column) = sums(row, column) / weights(row, column))
      }
    }
  }

  /** those between houses on canals */
  private def lowerPonds(): Unit = {
    val excesses = new SparseGrid(blocks)
    blocks.sideBySide(Iterator.range(0, blocks.count).filter(inland)) { number =>
      val block = blocks(number)
      val over = excess(block)
      if (over != null) block.foreach((row, column) => if (water.isInland(row, column)) excesses(row, column) = over(row, column))
    }
    for (body <- bodies if !body.exists(i => water.isCanal(i / columns, i % columns))) {
      val less = body.map(i => excesses(i / columns, i % columns)).sum / body.length
      if (less != 0) for (i <- body) own(i / columns, i % columns) = own(i / columns, i % columns) - less
    }
  }
}


private object WaterLevels {
  // the four neighbours that a row by row look has passed already
  private val rowsBeside = Array(0, -1, -1, -1)
  private val columnsBeside = Array(-1, -1, 0, 1)
}
