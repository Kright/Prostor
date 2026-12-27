package me.kright.prostor.light.lamp

import me.kright.gametools.flatarray.FlatView
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.light.LampVolume
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.GpuAddress

import java.util.BitSet
import scala.collection.immutable.ArraySeq

/** A cube around all lamps, cut into 4 × 4 × 4 cells. A cell of more than three lamps is cut again, and again, while that parts them: while more
 * than a half of them reach less far than its side. */
private[light] final class LampCube {
  private[light] val numbers = new LampNumbers
  private var fromX, fromY, fromZ = 0.0
  private var side = 0.0

  def bytes: Int = numbers.bytes

  def has(place: Pga3dPoint): Boolean = {
    val (x, y, z) = (place.x - fromX, place.y - fromY, place.z - fromZ)
    x >= 0 && x < side && y >= 0 && y < side && z >= 0 && z < side
  }

  /** numbers of the lamps of the cell that has a place, as shaders find them */
  def lampsAt(place: Pga3dPoint): ArraySeq[Int] = {
    var (x, y, z) = (4 * (place.x - fromX) / side, 4 * (place.y - fromY) / side, 4 * (place.z - fromZ) / side)
    var cell = LampBlock.indexOf(x.toInt, y.toInt, z.toInt)
    while (numbers.all(cell) < 0) {
      x = 4 * (x - x.toInt)
      y = 4 * (y - y.toInt)
      z = 4 * (z - z.toInt)
      cell = LampBlock.indexOf(x.toInt, y.toInt, z.toInt) - numbers.all(cell)
    }
    numbers.lampsOf(cell)
  }

  /** adds the lamps that shine into a ball */
  private[light] def markLamps(lamps: FlatView[LampVolume], x: Double, y: Double, z: Double, radius: Double, into: BitSet): Unit = {
    if (side > 0) markIn(block = 0, lamps, x - fromX, y - fromY, z - fromZ, side / 4, x, y, z, radius, into)
  }

  /** @param nearX the middle of the ball, metres from where the block begins
   *  @param side  of a cell of the block
   *  @param x     the middle in the world */
  private def markIn(block: Int, lamps: FlatView[LampVolume], nearX: Double, nearY: Double, nearZ: Double, side: Double,
                     x: Double, y: Double, z: Double, radius: Double, into: BitSet): Unit = {
    FastRange.cfor(LampBlock.begin(nearY - radius, side), _ < LampBlock.end(nearY + radius, side), _ + 1) { row =>
      FastRange.cfor(LampBlock.begin(nearZ - radius, side), _ < LampBlock.end(nearZ + radius, side), _ + 1) { line =>
        FastRange.cfor(LampBlock.begin(nearX - radius, side), _ < LampBlock.end(nearX + radius, side), _ + 1) { column =>
          val cell = block + LampBlock.indexOf(column, row, line)
          if (numbers.all(cell) < 0) {
            markIn(-numbers.all(cell), lamps, nearX - column * side, nearY - row * side, nearZ - line * side, side / 4, x, y, z, radius, into)
          }
          else {
            val first = numbers.firstOf(cell)
            FastRange.cfor(first, _ < first + numbers.countOf(cell), _ + 1) { i =>
              val lamp = numbers.all(i)
              if (!into.get(lamp) && lamps(lamp).isReaching(x, y, z, radius)) into.set(lamp)
            }
          }
        }
      }
    }
  }

  private[light] def build(lamps: FlatView[LampVolume], stack: LampStack): Unit = {
    var count = 0
    var (x, y, z) = (Double.PositiveInfinity, Double.PositiveInfinity, Double.PositiveInfinity)
    var (toX, toY, toZ) = (Double.NegativeInfinity, Double.NegativeInfinity, Double.NegativeInfinity)
    var i = 0
    while (i < lamps.size) {
      val lamp = lamps(i)
      if (lamp.reach > 0) {
        stack.put(count, i)
        count += 1
        x = Math.min(x, lamp.place.x - lamp.reach)
        y = Math.min(y, lamp.place.y - lamp.reach)
        z = Math.min(z, lamp.place.z - lamp.reach)
        toX = Math.max(toX, lamp.place.x + lamp.reach)
        toY = Math.max(toY, lamp.place.y + lamp.reach)
        toZ = Math.max(toZ, lamp.place.z + lamp.reach)
      }
      i += 1
    }
    numbers.clear()
    side = 0
    if (count > 0) {
      side = Math.max(toX - x, Math.max(toY - y, toZ - z))
      fromX = x
      fromY = y
      fromZ = z
      fill(numbers.takeBlock(), lamps, stack, depth = 0, first = 0, end = count, top = count, x, y, z, side / 4)
    }
  }

  private[light] def write(list: VulkanCommandList): GpuAddress[Int] = numbers.write(list)

  /** @param origin of the frame */
  private[light] def row(cells: GpuAddress[Int], origin: Pga3dPoint): LampCellsRow = {
    LampCellsRow(Pga3dPoint(fromX, fromY, fromZ) - origin, perMetre = if (side == 0) 0 else (4 / side).toFloat, cells, wide = if (side == 0) 0 else 1, high = 1)
  }

  /** fills a block by the lamps of its cell
   *
   * @param depth of the block, 0 for the first
   * @param first of the lamps in the stack
   * @param top   where the stack is free
   * @param x     where the block begins
   * @param side  of a cell of the block */
  private def fill(block: Int, lamps: FlatView[LampVolume], stack: LampStack, depth: Int, first: Int, end: Int, top: Int, x: Double, y: Double, z: Double, side: Double): Unit = {
    var i = first
    while (i < end) {
      stack.masks(i) = LampBlock.maskOf(lamps, stack.lamps(i), x, y, z, side)
      i += 1
    }
    stack.part(depth, first, end, top)
    var cell = 0
    while (cell < LampBlock.size) {
      val from = stack.startOf(depth, cell)
      val to = stack.startOf(depth, cell + 1)
      if (isToBeCut(lamps, stack, from, to, side)) {
        val inner = numbers.takeBlock()
        numbers.all(block + cell) = -inner
        fill(inner, lamps, stack, depth + 1, from, to, stack.startOf(depth, LampBlock.size), x + (cell & 3) * side, y + (cell >> 4) * side, z + (cell >> 2 & 3) * side, side / 4)
      } else if (from < to) {
        val list = numbers.takeList(block + cell, to - from)
        System.arraycopy(stack.lamps, from, numbers.all, list, to - from)
      }
      cell += 1
    }
  }

  private def isToBeCut(lamps: FlatView[LampVolume], stack: LampStack, from: Int, to: Int, side: Double): Boolean = to - from > 3 && {
    var small = 0
    var i = from
    while (i < to) {
      if (lamps(stack.lamps(i)).reach < side) small += 1
      i += 1
    }
    2 * small > to - from
  }
}
