package me.kright.prostor.light.lamp

import me.kright.gametools.flatarray.FlatView
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.light.LampVolume
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.GpuAddress

import java.util.Arrays
import scala.collection.immutable.ArraySeq

/** The lamps near a viewpoint: 256 × 64 × 256 m of cells alike, in blocks of 4 × 4 × 4. A block is built when a lamp in it has changed and when
 * it comes in as the viewpoint goes, the others are kept.
 *
 * @param room how many numbers it may take, about, 4 bytes each. Cells are of 4 m, or twice as large, and so on to 64, until all fits: where
 *             lamps reach far, small cells part none */
private[light] final class LampBlocks(room: Int) {
  private[light] var numbers = new LampNumbers
  private var other = new LampNumbers
  /** by block, and then the end of the last: where in `numbers` its lists are; the same for `other` */
  private var starts = new Array[Int](LampBlocks.mostBlocks + 1)
  private var otherStarts = new Array[Int](LampBlocks.mostBlocks + 1)
  private val isStale = new Array[Boolean](LampBlocks.mostBlocks)
  private var isAnyStale = false
  private var built = 0

  /** metres of a cell, 0 before the first `update` */
  private var side = 0.0
  /** of blocks, along x and z and along y */
  private var wide, high = 0
  private var fromX, fromY, fromZ = 0.0
  private var middleY = 0.0

  /** of blocks that are built */
  private val found = new LampMasks(LampBlocks.mostBlocks)
  /** by block: which one it was before, -1 if it is to be built */
  private val kept = new Array[Int](LampBlocks.mostBlocks)
  private val ofCells = new Array[Int](LampBlock.size)

  def cell: Double = side

  /** where it begins */
  def corner: Pga3dPoint = Pga3dPoint(fromX, fromY, fromZ)

  /** by the last `update` that has built */
  def blocksBuilt: Int = built

  def bytes: Int = numbers.bytes

  /** no lamp shines here */
  def isEmpty: Boolean = numbers.size == wide * high * wide * LampBlock.size

  def has(place: Pga3dPoint): Boolean = {
    val (x, y, z) = (place.x - fromX, place.y - fromY, place.z - fromZ)
    x >= 0 && x < wide * ofBlock && y >= 0 && y < high * ofBlock && z >= 0 && z < wide * ofBlock
  }

  /** numbers of the lamps of the cell that has a place, as shaders find them */
  def lampsAt(place: Pga3dPoint): ArraySeq[Int] = {
    val (x, y, z) = (((place.x - fromX) / side).toInt, ((place.y - fromY) / side).toInt, ((place.z - fromZ) / side).toInt)
    numbers.lampsOf(LampBlock.size * blockAt(x >> 2, y >> 2, z >> 2) + LampBlock.indexOf(x & 3, y & 3, z & 3))
  }

  /** a lamp has come here or is to go */
  private[light] def touch(lamps: FlatView[LampVolume], number: Int): Unit = if (side > 0) {
    val lamp = lamps(number)
    if (lamp.reach > 0) {
      foreachBlock(lamp) { (x, y, z) =>
        isStale(blockAt(x, y, z)) = true
        isAnyStale = true
      }
    }
  }

  /** [[update]] would place it anew */
  private[light] def isOff(viewpoint: Pga3dPoint): Boolean = {
    side == 0 || LampBlocks.isOff(viewpoint.x, fromX + LampBlocks.width / 2, step) || LampBlocks.isOff(viewpoint.z, fromZ + LampBlocks.width / 2, step) ||
      LampBlocks.isOff(viewpoint.y - LampBlocks.lower, middleY, LampBlocks.leastStep)
  }

  /** @return whether anything was built */
  private[light] def update(viewpoint: Pga3dPoint, lamps: FlatView[LampVolume]): Boolean = {
    if (!isOff(viewpoint) && !isAnyStale) return false

    val (oldX, oldY, oldZ, oldSide) = (fromX, fromY, fromZ, side)
    middleY = LampBlocks.whole(viewpoint.y - LampBlocks.lower, LampBlocks.leastStep)
    place(viewpoint, LampBlocks.leastStep)
    chooseCells(lamps)
    // by whole blocks, so that they are kept
    place(viewpoint, step)
    keep((fromX - oldX) / ofBlock, (fromY - oldY) / ofBlock, (fromZ - oldZ) / ofBlock, isSame = side == oldSide)
    find(lamps)
    putTogether()
    true
  }

  /** @param origin of the frame */
  private[light] def row(cells: GpuAddress[Int], origin: Pga3dPoint): LampCellsRow = {
    LampCellsRow(corner - origin, perMetre = (1 / side).toFloat, cells, wide = if (isEmpty) 0 else wide, high)
  }

  private[light] def write(list: VulkanCommandList): GpuAddress[Int] = numbers.write(list)

  private def ofBlock: Double = 4 * side

  /** the box goes by so many metres along x and z */
  private def step: Double = Math.min(Math.max(ofBlock, LampBlocks.leastStep), LampBlocks.height)

  private def place(viewpoint: Pga3dPoint, step: Double): Unit = {
    fromX = LampBlocks.whole(viewpoint.x - LampBlocks.width / 2, step)
    fromZ = LampBlocks.whole(viewpoint.z - LampBlocks.width / 2, step)
  }

  private def blockAt(x: Int, y: Int, z: Int): Int = (y * wide + z) * wide + x

  private def begin(metres: Double): Int = Math.max(0, Math.floor(metres / ofBlock).toInt)

  private def end(metres: Double, count: Int): Int = Math.min(count, Math.floor(metres / ofBlock).toInt + 1)

  /** the smallest cells for which the lamps here find room */
  private def chooseCells(lamps: FlatView[LampVolume]): Unit = {
    side = LampBlocks.leastCell / 2
    var need = Double.PositiveInfinity
    var volume = 0.0
    while (need > room && side < LampBlocks.largestCell) {
      side *= 2
      wide = (LampBlocks.width / ofBlock).toInt
      high = Math.max((LampBlocks.height / ofBlock).toInt, 1)
      fromY = middleY - high * ofBlock / 2
      if (side == LampBlocks.leastCell) volume = litVolume(lamps)
      // the cells on the side of a cone are in it too
      need = wide * high * wide * LampBlock.size + 1.5 * volume / (side * side * side)
    }
  }

  /** the cubic metres here that each lamp shines into, summed, about: by the middles of boxes of 32 × 16 × 32 m */
  private def litVolume(lamps: FlatView[LampVolume]): Double = {
    var boxes = 0L
    for (i <- FastRange(lamps.size)) {
      val lamp = lamps(i)
      if (lamp.reach > 0) {
        val (x, y, z, reach) = (lamp.place.x - fromX, lamp.place.y - fromY, lamp.place.z - fromZ, lamp.reach)
        var row = Math.max(LampBlocks.firstMiddle(y - reach, 16), 8)
        while (row < Math.min(y + reach, LampBlocks.height)) {
          var line = Math.max(LampBlocks.firstMiddle(z - reach, 32), 16)
          while (line < Math.min(z + reach, LampBlocks.width)) {
            var column = Math.max(LampBlocks.firstMiddle(x - reach, 32), 16)
            while (column < Math.min(x + reach, LampBlocks.width)) {
              val (dx, dy, dz) = (column - x, row - y, line - z)
              if (dx * dx + dy * dy + dz * dz < reach * reach && lamp.isConeMeeting(dx, dy, dz, radius = 0)) boxes += 1
              column += 32
            }
            line += 32
          }
          row += 16
        }
      }
    }
    boxes * 32.0 * 16 * 32
  }

  /** which blocks are as they were, after all has gone by so many */
  private def keep(byX: Double, byY: Double, byZ: Double, isSame: Boolean): Unit = {
    val isWhole = isSame && byX == Math.rint(byX) && byY == Math.rint(byY) && byZ == Math.rint(byZ)
    for (y <- FastRange(high)) {
      for (z <- FastRange(wide)) {
        for (x <- FastRange(wide)) {
          val (oldX, oldY, oldZ) = (x + byX, y + byY, z + byZ)
          val isThere = isWhole && oldX >= 0 && oldX < wide && oldY >= 0 && oldY < high && oldZ >= 0 && oldZ < wide
          val old = if (isThere) blockAt(oldX.toInt, oldY.toInt, oldZ.toInt) else -1
          kept(blockAt(x, y, z)) = if (old >= 0 && !isStale(old)) old else -1
        }
      }
    }
    built = 0
    for (i <- FastRange(wide * high * wide)) if (kept(i) < 0) built += 1
    Arrays.fill(isStale, false)
    isAnyStale = false
  }

  /** the lamps of all blocks that are not kept */
  private def find(lamps: FlatView[LampVolume]): Unit = {
    found.clear()
    // from the last lamp, for they are told from the last added
    FastRange.cfor(lamps.size - 1, _ >= 0, _ - 1) { i =>
      val lamp = lamps(i)
      if (lamp.reach > 0) {
        foreachBlock(lamp) { (x, y, z) =>
          val block = blockAt(x, y, z)
          if (kept(block) < 0) {
            val half = ofBlock / 2
            val (blockX, blockY, blockZ) = (fromX + x * ofBlock, fromY + y * ofBlock, fromZ + z * ofBlock)
            if (lamp.isReaching(blockX + half, blockY + half, blockZ + half, radius = half * Math.sqrt(3))) {
              found.add(block, i, LampBlock.maskOf(lamps, i, blockX, blockY, blockZ, side))
            }
          }
        }
      }
    }
  }

  /** those that the ball of a lamp may touch */
  private inline def foreachBlock(lamp: LampVolume)(inline body: (Int, Int, Int) => Unit): Unit = {
    val (x, y, z, reach) = (lamp.place.x - fromX, lamp.place.y - fromY, lamp.place.z - fromZ, lamp.reach)
    val (endX, endY, endZ) = (end(x + reach, wide), end(y + reach, high), end(z + reach, wide))
    FastRange.cfor(begin(y - reach), _ < endY, _ + 1) { row =>
      FastRange.cfor(begin(z - reach), _ < endZ, _ + 1) { line =>
        FastRange.cfor(begin(x - reach), _ < endX, _ + 1)(column => body(column, row, line))
      }
    }
  }

  /** what is kept and what was found, block after block */
  private def putTogether(): Unit = {
    val into = other
    into.clear()
    val blocks = wide * high * wide
    into.take(blocks * LampBlock.size)
    for (block <- FastRange(blocks)) {
      otherStarts(block) = into.size
      if (kept(block) >= 0) copy(kept(block), into, block) else build(into, block)
    }
    otherStarts(blocks) = into.size
    other = numbers
    numbers = into
    val oldStarts = starts
    starts = otherStarts
    otherStarts = oldStarts
  }

  private def copy(from: Int, into: LampNumbers, block: Int): Unit = {
    val length = starts(from + 1) - starts(from)
    val first = into.take(length)
    System.arraycopy(numbers.all, starts(from), into.all, first, length)
    for (i <- FastRange(LampBlock.size)) {
      val cell = numbers.all(from * LampBlock.size + i)
      into.all(block * LampBlock.size + i) = if (cell == 0) 0 else cell - starts(from) + first
    }
  }

  private def build(into: LampNumbers, block: Int): Unit = {
    val cells = block * LampBlock.size
    Arrays.fill(into.all, cells, cells + LampBlock.size, 0)
    if (!found.isEmpty(block)) {
      Arrays.fill(ofCells, 0)
      found.foreach(block)((_, cell) => ofCells(cell) += 1)
      for (i <- FastRange(LampBlock.size)) if (ofCells(i) > 0) ofCells(i) = into.takeList(cells + i, ofCells(i))
      found.foreach(block) { (lamp, cell) =>
        into.all(ofCells(cell)) = lamp
        ofCells(cell) += 1
      }
    }
  }
}


private[light] object LampBlocks {
  // metres
  private inline val width = 256.0
  private inline val height = 64.0
  private inline val leastCell = 4.0
  private inline val largestCell = 64.0
  /** what is lit is rather below the eye */
  private inline val lower = 8.0
  private inline val leastStep = 16.0

  private inline val mostBlocks = 1024

  /** the first middle of boxes of `size` that is not before a place */
  private def firstMiddle(metres: Double, size: Double): Double = (Math.ceil(metres / size - 0.5) + 0.5) * size

  private def whole(metres: Double, step: Double): Double = Math.rint(metres / step) * step

  /** a quarter more than what `whole` leaves, so one who walks to and fro builds nothing */
  private def isOff(place: Double, middle: Double, step: Double): Boolean = !(Math.abs(place - middle) <= 0.75 * step)
}
