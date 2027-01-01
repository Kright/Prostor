package me.kright.prostor.osm.source

import me.kright.prostor.model.{CellRange, WorldCell}

import java.nio.file.{Files, Path}

/** What is reckoned for all of a place and kept by blocks: a file for each that has something. */
private[osm] final class BlockFolder(folder: Path) {
  def fileOf(block: CellBlock): Path = folder.resolve(s"${block.ix} ${block.iz}").nn

  /** Once: a folder that is there stays as it is.
   *
   * @param write is given the folder to write into, which then takes the place of this one */
  def fill(write: BlockFolder => Unit): Unit =
    if (!Files.exists(folder)) WholeFile.writeFolder(folder)(beside => write(new BlockFolder(beside)))

  /** @param none of a block without a file, and for cells beyond the place */
  def ofCells[T <: AnyRef](cells: CellRange, none: T)(read: Path => T): WorldCell => T = new OfBlocks(cells, none, block => {
    val file = fileOf(block)
    if (Files.exists(file)) read(file) else none
  })
}
