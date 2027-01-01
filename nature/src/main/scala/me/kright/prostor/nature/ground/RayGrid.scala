package me.kright.prostor.nature.ground

import me.kright.prostor.nature.Land

/** A square of the land in cells of `1 << number` metres, as a mesh that lies nowhere over it. What a corner has follows from its place alone. One thread at a time.
 *
 * @param land asked for its plots alone */
private[nature] final class RayGrid(land: Land, val number: Int) {
  import RayGrid.*

  /** metres */
  val cell: Int = 1 << number
  /** the window whose texels it is made of */
  val level: Int = Math.max(number - 1, 0)
  private val texel = WindowLevel.texelOf(level)
  /** texels of a cell */
  private val step = Math.round(cell / texel).toInt
  /** texels of its cells and of one more to all sides, and one beyond these */
  private val across = (cells + 2) * step + 3
  private val ground = new Array[Float](across * across)
  /** metres by which the cells reach over the land, and the land over them */
  private val over, under = new Array[Double]((cells + 2) * (cells + 2))

  /** of each corner, rows along x */
  val heights: Array[Double] = new Array[Double](corners * corners)
  /** metres from there up to the land */
  val ups: Array[Double] = new Array[Double](corners * corners)
  /** how much the land falls in a metre along x and along z: the normal is (fallX, 1, fallZ) */
  val fallX, fallZ: Array[Double] = new Array[Double](corners * corners)

  /** @param column of the first corner, in cells from the zero of the world, as `row`
   *  @param heightAt metres, by the column and the row of a texel of [[level]] */
  def measure(column: Int, row: Int, heightAt: (Int, Int) => Float): Unit = {
    read((column - 1) * step - 1, (row - 1) * step - 1, heightAt)
    if (!land.plots.isEmpty) lowerPlots((column - 1) * step - 1, (row - 1) * step - 1)
    eachOf(cells + 2)(compare)
    eachOf(corners)(place)
  }

  private def read(firstColumn: Int, firstRow: Int, heightAt: (Int, Int) => Float): Unit =
    eachOf(across)((i, j) => ground(j * across + i) = heightAt(firstColumn + i, firstRow + j))

  /** the ground of a program has cells of its own there */
  private def lowerPlots(firstColumn: Int, firstRow: Int): Unit = {
    val around = (0.5 * step + 1) * texel * Math.sqrt(2)
    var j = 0
    while (j < across) {
      var i = 0
      while (i < across) {
        // the middle of a block as large as a cell
        val isNear = land.fromPlot((firstColumn + i + 0.5 * step) * texel, (firstRow + j + 0.5 * step) * texel, within = around + texel) < around
        if (isNear) for (k <- 0 until Math.min(step, across - j); l <- 0 until Math.min(step, across - i)) {
          val x = (firstColumn + i + l) * texel
          val z = (firstRow + j + k) * texel
          val at = (j + k) * across + i + l
          if (land.fromPlot(x, z, within = 2 * texel) < texel) ground(at) = Math.min(ground(at), land.height(x, z) - underPlots).toFloat
        }
        i += step
      }
      j += step
    }
  }

  private def compare(i: Int, j: Int): Unit = {
    val first = (j * step + 1) * across + i * step + 1
    val near = ground(first).toDouble
    val alongX = ground(first + step).toDouble
    val alongZ = ground(first + step * across).toDouble
    val far = ground(first + step * across + step).toDouble
    var most, least = 0.0
    var k = 0
    while (k <= step) {
      var l = 0
      while (l <= step) {
        val at = first + k * across + l
        val x = l.toDouble / step
        val z = k.toDouble / step
        val flat = if (x > z) near + (alongX - near) * x + (far - alongX) * z else near + (alongZ - near) * z + (far - alongZ) * x
        val height = ground(at).toDouble
        val bendX = ground(at - 1) + ground(at + 1) - 2 * height
        val bendZ = ground(at - across) + ground(at + across) - 2 * height
        most = Math.max(most, flat - height + Math.max(bendX, 0) + Math.max(bendZ, 0))
        least = Math.min(least, flat - height)
        l += 1
      }
      k += 1
    }
    over(j * (cells + 2) + i) = most
    under(j * (cells + 2) + i) = -least
  }

  private def place(i: Int, j: Int): Unit = {
    val at = ((j + 1) * step + 1) * across + (i + 1) * step + 1
    val ofCell = j * (cells + 2) + i
    val to = j * corners + i
    val down = mostOfFour(over, ofCell) + lower * cell
    heights(to) = ground(at) - down
    ups(to) = down + mostOfFour(under, ofCell) + overLand
    val half = step / 2
    fallX(to) = (ground(at - half) - ground(at + half)) / (2 * half * texel)
    fallZ(to) = (ground(at - half * across) - ground(at + half * across)) / (2 * half * texel)
  }

  private def mostOfFour(values: Array[Double], first: Int): Double =
    Math.max(Math.max(values(first), values(first + 1)), Math.max(values(first + cells + 2), values(first + cells + 3)))
}


private[nature] object RayGrid {
  inline val count = 5
  /** along a side */
  inline val cells = 32
  inline val corners = cells + 1
  /** metres a metre of a cell: the finer of two grids is over the other */
  private inline val lower = 0.05
  /** metres */
  private inline val underPlots = 0.5
  /** metres from the land to where the light is asked: cells that are drawn reach over it */
  private inline val overLand = 0.1

  private inline def eachOf(side: Int)(inline body: (Int, Int) => Unit): Unit = {
    var j = 0
    while (j < side) {
      var i = 0
      while (i < side) {
        body(i, j)
        i += 1
      }
      j += 1
    }
  }
}
