package me.kright.prostor.osm.source

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.model.HeightMap
import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

import java.nio.file.{Files, Path}
import java.util.stream.IntStream
import scala.collection.immutable.ArraySeq

/** Heights of a large place, in tiles that are read when somebody asks for a point in them. Over them lie coarser ones, each with every fourth point of the one below, and the last is one grid that is always there. Open sea has no tile. */
private[osm] final class TiledHeights(levels: ArraySeq[HeightLevel], override val waterLevel: Double) extends RegionHeights {
  override def bed(x: Double, z: Double): Double = levels(0).at(x, z).bed(x, z)

  override def bedNormal(x: Double, z: Double): Pga3dVector = levels(0).at(x, z).bedNormal(x, z)

  override def land(x: Double, z: Double): Double = levels(0).at(x, z).land(x, z)

  override def water(x: Double, z: Double): Double = levels(0).at(x, z).water(x, z)

  override def coarser(step: Double): RegionHeights = {
    val fitting = levels.lastIndexWhere(_.step <= step)
    if (fitting <= 0) this else new TiledHeights(levels.drop(fitting), waterLevel)
  }
}


private[osm] object TiledHeights {
  /** points along a side of a place that has one grid for all of it */
  val mostInOne = 1000

  /** @param folder that it writes, whole or not at all */
  def write(maker: HeightsMaker, folder: Path): Unit = WholeFile.writeFolder(folder) { beside =>
    val whole = maker.whole
    val levels = HeightTiles.levelsOf(whole.rows, whole.columns)
    val coarse = levels.tail.map(new CoarseHeights(_, whole))
    sideBySide(levels(0).count) { number =>
      val part = levels(0).part(number)
      if (!maker.isOpenSea(part)) {
        val heights = maker.part(part)
        HeightsFile.write(heights, beside.resolve(levels(0).nameOf(number)))
        coarse.foreach(_.take(part, heights))
      }
    }
    val corner = maker.part(GridPart(0, 0, 2, 2)).beds
    for (one <- coarse) sideBySide(one.tiles.count) { number =>
      val heights = one.of(number, corner.x, corner.z, maker.step, maker.waterLevel)
      if (heights != null) HeightsFile.write(heights, beside.resolve(one.tiles.nameOf(number)))
    }
    WholeFile.writeData(beside.resolve(index)) { out =>
      for (value <- ArraySeq(corner.x, corner.z, maker.step, maker.waterLevel)) out.writeDouble(value)
      out.writeInt(whole.rows)
      out.writeInt(whole.columns)
    }
  }

  def read(folder: Path): TiledHeights =
    WholeFile.readData(folder.resolve(index)) { in =>
      val (x, z, step, waterLevel) = (in.readDouble(), in.readDouble(), in.readDouble(), in.readDouble())
      new TiledHeights(HeightTiles.levelsOf(in.readInt(), in.readInt()).map(new HeightLevel(_, x, z, step, folder)), waterLevel)
    }

  private val index = "index"

  private def sideBySide(count: Int)(work: Int => Unit): Unit = IntStream.range(0, count).nn.parallel().nn.forEach(number => work(number))
}


/** One of the grids of a place, that of each `every`-th point.
 *
 * @param x    and `z` of its first point
 * @param finest metres between the points of the finest grid */
private[osm] final class HeightLevel(tiles: HeightTiles, x: Double, z: Double, finest: Double, folder: Path) {
  /** metres from a point of this one to the next */
  val step: Double = finest * tiles.every
  private val known = new RecentlyRead[GridHeights](tiles.count, HeightLevel.held)(number => {
    val file = folder.resolve(tiles.nameOf(number)).nn
    if (Files.exists(file)) HeightsFile.read(file) else HeightLevel.sea
  })
  if (tiles.count == 1) known(0)

  /** the tile with a point, which is right for this point and beside it */
  def at(x: Double, z: Double): GridHeights = known(tiles.at((z - this.z) / step, (x - this.x) / step))
}


private object HeightLevel {
  /** tiles of 0.7 MB */
  private val held = 128
  private val sea = {
    def flat(height: Double) = HeightMap.around(half = 1, cell = 1)((_, _) => height)
    new GridHeights(flat(HeightsMaker.bedOfSea), flat(0), waterLevel = 0)
  }
}


/** How a grid lies in tiles. A tile has the first points of the next ones too, and one more all around for the slope at its border.
 *
 * @param every from a point to the next in the finest grid
 * @param side  points from a tile to the next */
private[osm] final case class HeightTiles(rows: Int, columns: Int, every: Int, side: Int) {
  private val (down, across) = (Math.max(1, (rows + side - 2) / side), Math.max(1, (columns + side - 2) / side))

  def count: Int = down * across

  def nameOf(number: Int): String = s"$every ${number % across} ${number / across}"

  def part(number: Int): GridPart = {
    val (row, column) = (number / across * side, number % across * side)
    GridPart(row, column, Math.min(side + 1, rows - row), Math.min(side + 1, columns - column)).wider(1, GridPart(0, 0, rows, columns))
  }

  /** the number of the tile, for a point beyond the grid of the nearest one */
  def at(row: Double, column: Double): Int = Math.clamp((row / side).toLong, 0, down - 1) * across + Math.clamp((column / side).toLong, 0, across - 1)
}


private[osm] object HeightTiles {
  private val side = 200

  /** the finest first; the last is one tile */
  def levelsOf(rows: Int, columns: Int): ArraySeq[HeightTiles] = {
    val every = Iterator.iterate(1)(_ * 4).find(every => Math.max(rows, columns) <= TiledHeights.mostInOne * every).get
    for (one <- ArraySeq.from(Iterator.iterate(1)(_ * 4).takeWhile(_ <= every)))
      yield HeightTiles((rows + one - 2) / one + 1, (columns + one - 2) / one + 1, one, if (one == every) TiledHeights.mostInOne + 1 else side)
  }
}


/** A coarse grid while the finest is made; sea where nobody has said anything else. */
private final class CoarseHeights(val tiles: HeightTiles, whole: GridPart) {
  private val beds = Array.fill(tiles.rows * tiles.columns)(HeightsMaker.bedOfSea.toFloat)
  private val waters = new Array[Float](tiles.rows * tiles.columns)

  /** any thread */
  def take(part: GridPart, heights: GridHeights): Unit = {
    val rows = within(part.firstRow, part.endRow, tiles.rows, whole.rows)
    for (column <- within(part.firstColumn, part.endColumn, tiles.columns, whole.columns); row <- rows) {
      val (inRow, inColumn) = (Math.min(row * tiles.every, whole.rows - 1) - part.firstRow, Math.min(column * tiles.every, whole.columns - 1) - part.firstColumn)
      beds(row * tiles.columns + column) = heights.beds.heights(inRow, inColumn).toFloat
      waters(row * tiles.columns + column) = heights.waters.heights(inRow, inColumn).toFloat
    }
  }

  /** null for the open sea
   *
   * @param x    and `z` of the first point
   * @param step of the finest grid */
  def of(number: Int, x: Double, z: Double, step: Double, waterLevel: Double): GridHeights | Null = {
    val part = tiles.part(number)
    def map(of: Array[Float]): HeightMap = {
      val heights = ArrayView2dFlat[Double](part.rows, part.columns)
      part.foreach((row, column) => heights(row - part.firstRow, column - part.firstColumn) = of(row * tiles.columns + column))
      new HeightMap(x + part.firstColumn * step * tiles.every, z + part.firstRow * step * tiles.every, step * tiles.every, heights)
    }
    var isSea = true
    part.foreach((row, column) => { val i = row * tiles.columns + column; isSea &= beds(i) == HeightsMaker.bedOfSea && waters(i) == 0 })
    if (isSea) null else new GridHeights(map(beds), map(waters), waterLevel)
  }

  /** those points of a coarse row whose fine ones are in a part of it; the last one is at the end, however far it would be */
  private def within(from: Int, until: Int, count: Int, fine: Int): Range = {
    def at(i: Int): Int = Math.min(i * tiles.every, fine - 1)
    val first = (from + tiles.every - 1) / tiles.every
    var last = Math.min(first, count)
    while (last < count && at(last) < until) last += 1
    (if (first < count && at(first) >= from) first else Math.min(first, count)) until last
  }
}
