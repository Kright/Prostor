package me.kright.prostor.osm.source

import me.kright.prostor.model.{CellRange, WorldCell}

/** What is known of a cell by its block, read from the disk when the first cell of it is asked for.
 *
 * @param none for cells beyond the place */
private[osm] final class OfBlocks[T <: AnyRef](cells: CellRange, none: T, read: CellBlock => T) extends (WorldCell => T) {
  private val blocks = CellBlock.around(cells)
  private val columns = blocks.last.ix - blocks.head.ix + 1
  private val held = new RecentlyRead[T](blocks.length, OfBlocks.most)(number => read(blocks(number)))

  override def apply(cell: WorldCell): T = if (!cells.contains(cell)) none else {
    val block = CellBlock.of(cell)
    held((block.iz - blocks.head.iz) * columns + block.ix - blocks.head.ix)
  }
}


private object OfBlocks {
  /** some kB each; cells are made in rings around the eye, and one of 80 km goes through so many blocks */
  private val most = 512
}
