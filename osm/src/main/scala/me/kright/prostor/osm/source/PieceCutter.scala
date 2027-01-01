package me.kright.prostor.osm.source

import me.kright.prostor.model.{CellRange, WorldCell}
import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Cells of a city, block by block side by side: of all that is known as places of nodes only a block in work is there as shapes.
 *
 * @param isOpenSea there is water all around, and no coast in sight to tell it */
private[osm] final class PieceCutter(piece: MapPiece, workers: SideBySide, isOpenSea: Boolean, told: String => Unit) {
  /** @param write called by several threads, once for each block
   * @return what is broken and left out */
  def cut(cells: ArraySeq[WorldCell], write: (CellBlock, ArraySeq[(WorldCell, MapFeatures)]) => Unit): Set[OsmId] = {
    val blocks = cells.groupBy(CellBlock.of).toArray.sortBy((_, cells) => cells.map(cell => Math.hypot(cell.middleX, cell.middleZ)).min)
    val numbers = blocks.zipWithIndex.map { case ((block, _), number) => block -> number }.toMap
    val contents = Array.fill(blocks.length)(new BlockContent)

    // which blocks a thing comes to; a house with parts farther than a street
    def deal(box: GroundBox, take: BlockContent => Unit): Unit = {
      val touched = CellRange.around(box.west - CellCutter.marginOfParts, box.north - CellCutter.marginOfParts, box.east + CellCutter.marginOfParts, box.south + CellCutter.marginOfParts, RegionCell.side)
      for (block <- CellBlock.around(touched); number <- numbers.get(block)) take(contents(number))
    }

    val boxes = workers.map(piece.ways.length)(i => GroundBox.around(piece.ways(i).nodes.iterator.map(piece.place)))
    val ofWay = mutable.LongMap.empty[GroundBox]
    for (i <- piece.ways.indices) {
      ofWay(piece.ways(i).id) = boxes(i)
      if (FeatureTags.isWayRead(piece.ways(i))) deal(boxes(i), _.ways += i)
    }
    for ((relation, i) <- piece.relations.zipWithIndex) {
      val box = relation.members.iterator.filter(_.of.kind == OsmKind.Way).flatMap(member => ofWay.get(member.of.number)).foldLeft(GroundBox.none)(_.and(_))
      deal(box, _.relations += i)
    }
    for ((spot, i) <- piece.spots.zipWithIndex) deal(GroundBox(spot.place.x, spot.place.z, spot.place.x, spot.place.z), _.spots += i)
    val sea = seaOf(cells)

    val share = new WorkShare("cells", blocks.length, told)
    val broken = workers.map(blocks.length) { number =>
      val (own, content) = (blocks(number)(1), contents(number))
      val maker = new FeatureMaker(piece.place, piece.way)
      content.relations.foreach(i => maker.add(piece.relations(i)))
      content.ways.foreach(i => maker.add(piece.ways(i)))
      val features = maker.result
      val cutter = new CellCutter(CellRange(own.map(_.ix).min, own.map(_.iz).min, own.map(_.ix).max, own.map(_.iz).max, RegionCell.side))
      cutter.add(new MapFeatures(ArraySeq.from(content.spots.iterator.map(piece.spots(_))), features.lines, features.areas ++ sea))
      val wanted = own.toSet
      write(blocks(number)(0), ArraySeq.from(cutter.result.filter((cell, _) => wanted.contains(cell))))
      contents(number) = new BlockContent
      share.advance()
      maker.broken.toSet
    }
    broken.foldLeft(Set.empty[OsmId])(_ ++ _)
  }

  /** of all blocks at once, for one of them may have no coast in sight */
  private def seaOf(cells: ArraySeq[WorldCell]): ArraySeq[MapArea] = {
    val box = GroundShape.rectangle(cells.map(_.west).min, cells.map(_.north).min, cells.map(_.east).max, cells.map(_.south).max)
    if (isOpenSea) ArraySeq(Coast.sea(box)) else {
      val maker = new FeatureMaker(piece.place, piece.way)
      for (way <- piece.ways if Coast.isCoast(way.tags)) maker.add(way)
      Coast.areas(maker.coasts, box)
    }
  }
}


private final class BlockContent {
  val spots, ways, relations = mutable.ArrayBuffer.empty[Int]
}


private final case class GroundBox(west: Double, north: Double, east: Double, south: Double) {
  def and(other: GroundBox): GroundBox = GroundBox(Math.min(west, other.west), Math.min(north, other.north), Math.max(east, other.east), Math.max(south, other.south))
}


private object GroundBox {
  /** of nothing: it touches no cell */
  val none: GroundBox = GroundBox(Double.PositiveInfinity, Double.PositiveInfinity, Double.NegativeInfinity, Double.NegativeInfinity)

  def around(places: Iterator[GroundPoint | Null]): GroundBox = {
    var (west, north, east, south) = (none.west, none.north, none.east, none.south)
    for (case place: GroundPoint <- places) {
      west = Math.min(west, place.x)
      north = Math.min(north, place.z)
      east = Math.max(east, place.x)
      south = Math.max(south, place.z)
    }
    GroundBox(west, north, east, south)
  }
}
