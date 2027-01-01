package me.kright.prostor.osm

import me.kright.prostor.model.WorldCell
import me.kright.prostor.osm.source.{CellBlock, SideBySide}
import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Reckons the bridges of a place, those that have to do with each other at once and the others side by side: with each other are those in one cell or in cells that touch, for the ways of a cell are known a little beyond it.
 * So the bridges of a block are what they would be if all of a place were reckoned together.
 *
 * @param read a cell with its ways alone; called by several threads */
private[osm] final class BridgeMaker(cells: ArraySeq[WorldCell], read: WorldCell => RegionCell, heights: RegionHeights, workers: SideBySide) {
  /** of all blocks that have one */
  def result: Map[CellBlock, BridgeDecks] = {
    val groups = groupsOf(withBridges)
    val made = workers.map(groups.length) { i =>
      val own = groups(i).map(read)
      val decks = BridgeDecks.of(own, heights)
      ArraySeq.from(own.groupBy(cell => CellBlock.of(cell.square))).map((block, inBlock) => block -> BridgeMaker.partOf(decks, inBlock))
    }
    made.iterator.flatten.to(ArraySeq).groupMap(_(0))(_(1)).map((block, parts) => block -> BridgeMaker.together(parts)).filter(_(1).pieces.nonEmpty)
  }

  /** and those with steps that lead up to one, in the order of the place */
  private def withBridges: ArraySeq[WorldCell] = {
    val facts = workers.map(cells.length) { i =>
      val cell = read(cells(i))
      val onBridges = cell.streets.filter(_.isBridge).flatMap(_.nodes) ++ cell.rails.filter(_.isBridge).flatMap(_.nodes)
      (nodes = onBridges.toSet, steps = cell.streets.filter(street => street.kind == StreetKind.Steps && !street.isBridge).map(steps => (id = steps.id, nodes = steps.nodes)))
    }
    val nodes = mutable.HashSet.from(facts.iterator.flatMap(_.nodes))
    val leading = mutable.HashSet.from(facts.iterator.flatMap(_.steps).filter(_.nodes.exists(nodes.contains)).map(_.id))
    cells.indices.filter(i => facts(i).nodes.nonEmpty || facts(i).steps.exists(steps => leading.contains(steps.id))).map(cells(_)).to(ArraySeq)
  }

  private def groupsOf(cells: ArraySeq[WorldCell]): ArraySeq[ArraySeq[WorldCell]] = {
    val numbers = cells.zipWithIndex.toMap
    val left = mutable.HashSet.from(cells)
    val groups = ArraySeq.newBuilder[ArraySeq[WorldCell]]
    for (first <- cells if left.remove(first)) {
      val group = mutable.ArrayBuffer(first)
      var next = 0
      while (next < group.length) {
        val cell = group(next)
        for (dz <- -1 to 1; dx <- -1 to 1; beside = WorldCell(cell.ix + dx, cell.iz + dz, cell.side) if left.remove(beside)) group += beside
        next += 1
      }
      groups += group.sortBy(numbers).to(ArraySeq)
    }
    groups.result()
  }
}


private object BridgeMaker {
  private def partOf(decks: BridgeDecks, cells: ArraySeq[RegionCell]): BridgeDecks = {
    val pieces = mutable.HashMap.empty[(Long, Long), DeckPiece]
    for (cell <- cells; nodes <- cell.streets.filter(decks.carries).map(_.nodes) ++ cell.rails.filter(_.isBridge).map(_.nodes); i <- 0 until nodes.length - 1) {
      val key = (Math.min(nodes(i), nodes(i + 1)), Math.max(nodes(i), nodes(i + 1)))
      decks.pieces.get(key).foreach(pieces(key) = _)
    }
    new BridgeDecks(decks.spans, pieces, cells.iterator.flatMap(_.streets).map(_.id).filter(decks.ways.contains).toSet)
  }

  /** with the spans that their pieces are of */
  private def together(parts: ArraySeq[BridgeDecks]): BridgeDecks = {
    val spans = ArraySeq.newBuilder[BridgeSpan]
    val pieces = mutable.HashMap.empty[(Long, Long), DeckPiece]
    var count = 0
    for (part <- parts) {
      val numbers = mutable.HashMap.empty[Int, Int]
      for ((key, piece) <- part.pieces) {
        val number = numbers.getOrElseUpdate(piece.span, {
          spans += part.spans(piece.span)
          count += 1
          count - 1
        })
        pieces(key) = new DeckPiece(number, piece.points)
      }
    }
    new BridgeDecks(spans.result(), pieces, parts.iterator.flatMap(_.ways).toSet)
  }
}
