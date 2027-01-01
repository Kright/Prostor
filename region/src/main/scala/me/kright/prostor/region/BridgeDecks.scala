package me.kright.prostor.region

import me.kright.gametools.flatarray.{FlatArray, FlatBuffer, FlatView}
import me.kright.gametools.mathutil.FastRange

import scala.collection.immutable.ArraySeq

/** How high the bridges of a region go, of streets and rails: from the ground to the ground without a step, and over what they cross as far as their slope allows. Any thread asks.
 *
 * @param pieces by the ids of two neighbouring nodes, the lesser first
 * @param ways   ids of streets that go over the ground and are no bridges: steps that lead up to one */
final class BridgeDecks(val spans: ArraySeq[BridgeSpan], val pieces: collection.Map[(Long, Long), DeckPiece], val ways: collection.Set[Long]) {
  /** Whether it goes over the ground: all bridges, and steps that lead up to one. */
  def carries(street: Street): Boolean = street.isBridge || ways.contains(street.id)

  /** The middle of a street or a rail on a bridge, a point every 8 m at least and at each of its own. A line that is on none has no height here: it lies on the sea. */
  def line(line: GroundLine, nodes: Array[Long]): FlatArray[DeckPoint] = {
    val points = FlatBuffer[DeckPoint]()
    for (i <- FastRange(nodes.length - 1)) {
      val piece = pieces.getOrElse((Math.min(nodes(i), nodes(i + 1)), Math.max(nodes(i), nodes(i + 1))), null)
      val (from, to) = (line.points(i), line.points(i + 1))
      if (piece == null) {
        if (points.size == 0) points += DeckPoint(from.x, 0, from.z, 0, 0)
        points += DeckPoint(to.x, 0, to.z, 0, 0)
      } else {
        val count = piece.points.size
        val isAsStored = nodes(i) < nodes(i + 1)
        for (k <- FastRange(if (points.size == 0) 0 else 1, count)) points += piece.points(if (isAsStored) k else count - 1 - k)
      }
    }
    FlatArray.from(points: FlatView[DeckPoint])
  }

  /** the span that a piece between two neighbouring nodes belongs to; null where there is no bridge */
  def spanOf(from: Long, to: Long): BridgeSpan | Null = {
    val piece = pieces.getOrElse((Math.min(from, to), Math.max(from, to)), null)
    if (piece == null) null else spans(piece.span)
  }
}


object BridgeDecks {
  /** of the reckoning, as that of [[RegionHeights]] */
  val version = 4

  val none: BridgeDecks = new BridgeDecks(ArraySeq.empty, Map.empty, Set.empty)

  /** Nobody tells how high a bridge is, so it is reckoned, for all bridges at once: they may go through several cells and over one another.
   *
   * @param cells that have the bridges and what is under them; of their own `decks` nothing is asked */
  def of(cells: ArraySeq[RegionCell], heights: RegionHeights): BridgeDecks = new DeckPlanner(cells, heights).result
}


/** Of a bridge between two neighbouring nodes.
 *
 * @param span   its number in [[BridgeDecks.spans]]
 * @param points from the node with the lesser id to the other */
final class DeckPiece(val span: Int, val points: FlatArray[DeckPoint])
