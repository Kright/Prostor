package me.kright.prostor.osm.source

import me.kright.prostor.model.WorldCell
import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

import java.nio.file.{Files, Path}
import java.util.concurrent.ConcurrentHashMap
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*

/** Which cells are cut, and which of them are the open sea, of which nothing else is written: some bytes for a block of 4 km. Any thread. */
private[osm] final class CellIndex(file: Path) {
  private val blocks = new ConcurrentHashMap[CellBlock, CutCells]
  read()

  /** and what another program has written since */
  def read(): Unit = if (Files.exists(file)) WholeFile.readData(file) { in =>
    for (_ <- 0 until in.readInt()) blocks.put(CellBlock(in.readInt(), in.readInt()), CutCells(in.readLong(), in.readLong(), OsmId(OsmKind.Way, in.readLong()), in.readDouble()))
  }

  def has(cell: WorldCell): Boolean = {
    val block = blockOf(cell)
    block != null && (block.cut & bit(cell)) != 0
  }

  def isOpenSea(cell: WorldCell): Boolean = {
    val block = blockOf(cell)
    block != null && (block.openSea & bit(cell)) != 0
  }

  /** the sea of one that is nothing else */
  def sea(cell: WorldCell): MapArea = {
    val block = blockOf(cell).nn
    MapArea(block.sea, GroundShape.of(cell), block.wholeSea, Coast.tags)
  }

  def add(block: CellBlock, cells: ArraySeq[(WorldCell, MapFeatures)]): Unit = {
    val seas = cells.filter((cell, features) => CellIndex.isOpenSea(cell, features))
    val sea = seas.headOption.map(_(1).areas(0))
    val own = CutCells(cells.map((cell, _) => bit(cell)).foldLeft(0L)(_ | _), seas.map((cell, _) => bit(cell)).foldLeft(0L)(_ | _), sea.fold(OsmId(OsmKind.Way, 0))(_.id), sea.fold(0.0)(_.wholeArea))
    blocks.merge(block, own, (before, now) => (if (now.openSea != 0) now else before).copy(cut = before.cut | now.cut, openSea = before.openSea & ~now.cut | now.openSea))
  }

  def write(): Unit = WholeFile.writeData(file) { out =>
    val all = blocks.asScala.toVector
    out.writeInt(all.length)
    for ((block, cells) <- all) {
      out.writeInt(block.ix)
      out.writeInt(block.iz)
      out.writeLong(cells.cut)
      out.writeLong(cells.openSea)
      out.writeLong(cells.sea.number)
      out.writeDouble(cells.wholeSea)
    }
  }

  private def blockOf(cell: WorldCell): CutCells | Null = blocks.get(CellBlock.of(cell))

  private def bit(cell: WorldCell): Long = 1L << CellBlock.of(cell).numberOf(cell)
}


private[osm] object CellIndex {
  /** nothing in it but one sea from border to border */
  def isOpenSea(cell: WorldCell, features: MapFeatures): Boolean =
    features.spots.isEmpty && features.lines.isEmpty && features.areas.length == 1 && features.areas(0).tags == Coast.tags && features.areas(0).shape.area == cell.side * cell.side
}


/** By a bit for each cell of a block.
 *
 * @param sea      the coast that it is told by, for all the open sea of the block
 * @param wholeSea square metres of the sea of the place */
private final case class CutCells(cut: Long, openSea: Long, sea: OsmId, wholeSea: Double)
