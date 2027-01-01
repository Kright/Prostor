package me.kright.prostor.nature.ground

import me.kright.prostor.nature.{GroundLimits, Land}
import me.kright.prostor.vulkan.{VulkanDevice, VulkanUploadWrite}

import java.lang.foreign.ValueLayout
import java.util.stream.IntStream

/** One square window on the land, as it lies on the card. What a texel holds follows from its place and nothing else, so it is the same whichever way the eye has come.
 * [[moveTo]] is for one thread at a time.
 *
 * @param number of the layer; a texel is `finest` metres in the layer 0, twice as many in each next one */
private[nature] final class WindowLevel(land: Land, number: Int, images: WindowImages)(using device: VulkanDevice) {
  import WindowLevel.*

  val texel: Double = texelOf(number)
  private val heights = new Array[Float](side * side)
  private var firstColumn, firstRow = 0
  private var isEmpty = true

  /** Counts what the window did not have and sends it to the card.
   *
   * @param coarser windows for hills far around, filled before this one */
  def moveTo(column: Int, row: Int, coarser: WindowLevel): Unit = {
    val (wasColumn, wasRow) = (firstColumn, firstRow)
    val hasMuch = !isEmpty && Math.abs(column - wasColumn) < side && Math.abs(row - wasRow) < side
    isEmpty = false
    firstColumn = column
    firstRow = row
    if (!hasMuch) {
      measure(column, row, side, side)
      send(column, row, side, side, coarser)
    } else {
      val columns = Math.abs(column - wasColumn)
      val rows = Math.abs(row - wasRow)
      val newColumn = if (column > wasColumn) wasColumn + side else column
      val newRow = if (row > wasRow) wasRow + side else row
      val keptColumn = Math.max(column, wasColumn)
      if (columns > 0) measure(newColumn, row, columns, side)
      if (rows > 0) measure(keptColumn, newRow, side - columns, rows)
      if (columns > 0) send(newColumn, row, columns, side, coarser)
      if (rows > 0) send(keptColumn, newRow, side - columns, rows, coarser)
    }
  }

  /** The height at a texel that is whole by the [[WindowRoom]] of this level: there [[moveTo]] writes nothing, so any thread may ask. */
  def whole(column: Int, row: Int): Float = heights(indexOf(column, row))

  /** of the window, or asked if it is not there */
  private def heightAt(column: Int, row: Int): Double =
    if (column >= firstColumn && column < firstColumn + side && row >= firstRow && row < firstRow + side) heights(indexOf(column, row))
    else askedAt(column, row)

  /** a cell of the mesh is two texels wide; one of 4 m does not reach over the side of a bridge yet */
  private def askedAt(column: Int, row: Int): Float =
    (if (texel < 4) land.heightAround(column * texel, row * texel) else land.drawnHeight(column * texel, row * texel, cell = 2.5 * texel)).toFloat

  private def measure(column: Int, row: Int, width: Int, height: Int): Unit = eachRow(row, height, width) { atRow =>
    var i = column
    while (i < column + width) {
      heights(indexOf(i, atRow)) = askedAt(i, atRow)
      i += 1
    }
  }

  /** in up to four rectangles, for the window goes on at the other edge of the image */
  private def send(column: Int, row: Int, width: Int, height: Int, coarser: WindowLevel): Unit = {
    var atRow = row
    while (atRow < row + height) {
      val nextRow = Math.min((atRow | (side - 1)) + 1, row + height)
      var atColumn = column
      while (atColumn < column + width) {
        val nextColumn = Math.min((atColumn | (side - 1)) + 1, column + width)
        sendPart(atColumn, atRow, nextColumn - atColumn, nextRow - atRow, coarser)
        atColumn = nextColumn
      }
      atRow = nextRow
    }
  }

  private def sendPart(column: Int, row: Int, width: Int, height: Int, coarser: WindowLevel): Unit = {
    val x = column & (side - 1)
    val y = row & (side - 1)
    device.uploads.awaitRoom(width.toLong * height * bytesOfTexel) {
      device.uploads.fillPart(images.heights, x, y, width, height, layer = number) { to =>
        var i = 0
        while (i < width * height) {
          to.segment.set(ValueLayout.JAVA_FLOAT, to.offset + 4L * i, heights((y + i / width) * side + x + i % width))
          i += 1
        }
      }
      device.uploads.fillPart(images.looks, x, y, width, height, layer = number) { looks =>
        device.uploads.fillPart(images.marks, x, y, width, height, layer = number) { marks =>
          eachRow(row, height, width)(atRow => writeRow(column, atRow, width, looks, marks, (atRow - row) * width, coarser))
        }
      }
    }
  }

  private def writeRow(column: Int, row: Int, width: Int, looks: VulkanUploadWrite, marks: VulkanUploadWrite, first: Int, coarser: WindowLevel): Unit = {
    val z = row * texel
    var i = 0
    while (i < width) {
      val x = (column + i) * texel
      val height = heightAt(column + i, row)
      val leanX = heightAt(column + i - 1, row) - heightAt(column + i + 1, row)
      val leanZ = heightAt(column + i, row - 1) - heightAt(column + i, row + 1)
      val share = 1 / Math.sqrt(leanX * leanX + leanZ * leanZ + 4 * texel * texel)

      var fromRoad, aside = noRoad
      var paint = 0
      val road = land.nearestRoad(x, z)
      if (road >= 0) {
        val line = land.roadLines(road)
        aside = line.aside(x, z, line.nearestOnGround(x, z))
        fromRoad = land.fromRoad(line, x, z)
        paint = RoadPaint.of(line.road).code
      }
      val fromPlot = land.fromPlot(x, z, within = Math.max(plotTexels * texel, GroundLimits.told))
      val cover = land.limits.cover(land.cover(x, z), height, 2 * texel * share, Math.min(Math.min(fromRoad, land.fromBridge(x, z)), fromPlot), land.water)

      val look = looks.offset + 8L * (first + i)
      setHalf(looks, look, leanX * share)
      setHalf(looks, look + 2, leanZ * share)
      setHalf(looks, look + 4, fromRoad)
      setHalf(looks, look + 6, aside)
      marks.segment.set(ValueLayout.JAVA_INT, marks.offset + 4L * (first + i), byte(cover) | byte(openness(x, z, height, coarser) * land.skyUnderBridges(x, height, z)) << 8 | Math.clamp(Math.round(128 + 64 * fromPlot / texel), 0, 255) << 16 | paint << 24)
      i += 1
    }
  }

  private def setHalf(to: VulkanUploadWrite, offset: Long, value: Double): Unit =
    to.segment.set(ValueLayout.JAVA_SHORT, offset, java.lang.Float.floatToFloat16(value.toFloat))

  private def openness(x: Double, z: Double, height: Double, coarser: WindowLevel): Double = {
    var sum = 0.0
    var i = 0
    while (i < wayX.length) {
      var steepest = 0.0
      var far = 1.5 * coarser.texel
      while (far < 40 * coarser.texel) {
        val hill = coarser.heightAt(Math.round((x + wayX(i) * far) / coarser.texel).toInt, Math.round((z + wayZ(i) * far) / coarser.texel).toInt)
        steepest = Math.max(steepest, (hill - height) / far)
        far *= 2.2
      }
      sum += 1 / (1 + steepest * steepest)
      i += 1
    }
    sum / wayX.length
  }

  /** A strip that a flight needs is for one thread, or the loop would share its core with those that were woken; more is for more of them. */
  private inline def eachRow(from: Int, count: Int, width: Int)(inline body: Int => Unit): Unit = {
    val parts = Math.clamp(count.toLong * width / ofThread, 1, count)
    if (parts == 1) rows(from, from + count)(body)
    else IntStream.range(0, parts).nn.parallel().nn.forEach(part => rows(from + part * count / parts, from + (part + 1) * count / parts)(body))
  }

  private inline def rows(from: Int, until: Int)(inline body: Int => Unit): Unit = {
    var row = from
    while (row < until) {
      body(row)
      row += 1
    }
  }
}


private[nature] object WindowLevel {
  inline val count = 9
  /** texels */
  inline val side = 512
  /** metres of a texel of the finest */
  inline val finest = 0.25
  /** windows go by so many texels */
  inline val step = 8
  /** of the three images */
  private inline val bytesOfTexel = 16
  /** texels to the border of a plot that a byte tells */
  private inline val plotTexels = 2.0
  /** texels */
  private inline val ofThread = 8192
  /** metres, where there is no road */
  private inline val noRoad = 60.0
  private val wayX = Array.tabulate(8)(i => Math.cos(i * Math.PI / 4))
  private val wayZ = Array.tabulate(8)(i => Math.sin(i * Math.PI / 4))

  def texelOf(level: Int): Double = finest * (1 << level)

  private def indexOf(column: Int, row: Int): Int = (row & (side - 1)) * side + (column & (side - 1))

  private def byte(share: Double): Int = Math.round(255 * share).toInt
}
