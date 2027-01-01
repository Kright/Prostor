package me.kright.prostor.region

import me.kright.gametools.mathutil.FastRange

/** Which points of a grid are in water, and in what kind of it: a byte a point where there is some. */
private[region] final class WaterMask(val blocks: GridBlocks) {
  import WaterMask.*

  private val kinds = new Array[Array[Byte] | Null](blocks.count)

  def apply(row: Int, column: Int): Int = {
    val block = kinds(blocks.of(row, column))
    if (block == null) 0 else block(GridBlocks.within(row, column))
  }

  /** Threads may do so side by side, each in blocks of its own. */
  def add(row: Int, column: Int, kind: Int): Unit = if (kind != 0) {
    val number = blocks.of(row, column)
    val known = kinds(number)
    val block = if (known != null) known else new Array[Byte](GridBlocks.side * GridBlocks.side)
    if (known == null) kinds(number) = block
    block(GridBlocks.within(row, column)) = (block(GridBlocks.within(row, column)) | kind).toByte
  }

  def set(row: Int, column: Int, kind: Int): Unit =
    if (kind != 0 || kinds(blocks.of(row, column)) != null) {
      add(row, column, wet)
      kinds(blocks.of(row, column)).nn(GridBlocks.within(row, column)) = kind.toByte
    }

  inline def isWet(row: Int, column: Int): Boolean = (this(row, column) & wet) != 0

  inline def isSea(row: Int, column: Int): Boolean = (this(row, column) & sea) != 0

  inline def isRiver(row: Int, column: Int): Boolean = (this(row, column) & river) != 0

  inline def isCanal(row: Int, column: Int): Boolean = (this(row, column) & canal) != 0

  /** of a river, a lake or a canal, whose level nobody knows yet */
  inline def isInland(row: Int, column: Int): Boolean = (this(row, column) & (wet | sea)) == wet

  /** has points of which all these are true and none of the others
   *
   * @param isOf and `isNotOf`: kinds */
  def has(part: GridPart, isOf: Int, isNotOf: Int = 0): Boolean =
    blocks.touching(part).exists { number =>
      val block = kinds(number)
      block != null && {
        val own = blocks(number)
        rows(own, part).exists(row => columns(own, part).exists(column => (block(GridBlocks.within(row, column)) & (isOf | isNotOf)) == isOf))
      }
    }

  /** nothing but sea */
  def isOpenSea(part: GridPart): Boolean =
    blocks.touching(part).forall { number =>
      val block = kinds(number)
      block != null && {
        val own = blocks(number)
        rows(own, part).forall(row => columns(own, part).forall(column => (block(GridBlocks.within(row, column)) & sea) != 0))
      }
    }

  private def rows(one: GridPart, other: GridPart): Range = Math.max(one.firstRow, other.firstRow) until Math.min(one.endRow, other.endRow)

  private def columns(one: GridPart, other: GridPart): Range = Math.max(one.firstColumn, other.firstColumn) until Math.min(one.endColumn, other.endColumn)

  def grid(part: GridPart, kind: Int): HeightGrid = new HeightGrid(part).fill((row, column) => if ((this(row, column) & kind) != 0) 1 else 0)
}


private[region] object WaterMask {
  val (wet, sea, river, canal) = (1, 2, 4, 8)

  /** 0 for what makes no bed */
  def of(kind: WaterKind): Int = kind match {
    case WaterKind.Stream | WaterKind.Basin => 0
    case WaterKind.Sea => wet | sea
    case WaterKind.River => wet | river
    case WaterKind.Canal => wet | canal
    case _ => wet
  }
}
