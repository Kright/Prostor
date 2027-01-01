package me.kright.prostor.region


import me.kright.prostor.model.WorldCell

import scala.collection.immutable.ArraySeq

/** All that stands and lies in a square of 500 m, metres from the middle of its region: x to the east, z to the south, y over the sea. Never changes, so any thread may have it.
 *
 * What stands somewhere is in one cell, a house by the middle of all of it, a [[RegionSpot]] by its place; what lies wide, [[RegionArea]], [[RegionWater]] and [[RegionRow]], is cut at the border.
 * Only streets and rails go beyond it, by [[RegionCell.margin]], the same to the bit in both cells: who makes a surface of them makes it with the margin, and cuts it then.
 *
 * @param heights    of the ground and of the water, here and in the margin at least
 * @param decks      how high the bridges are, for a bridge goes through several cells; those of the whole region may be given
 * @param areas      the largest first, so that each lies on those before it
 * @param footprints of all houses in the cell and up to [[RegionCell.margin]] around it, for who makes the ground between them; those of open roofs are not among them
 * @param place      where on the Earth it is, for who follows the customs of lands; null for one that is nowhere */
final case class RegionCell(square: WorldCell, heights: RegionHeights, decks: BridgeDecks = BridgeDecks.none, buildings: ArraySeq[Building] = ArraySeq.empty, streets: ArraySeq[Street] = ArraySeq.empty,
                            rails: ArraySeq[Rail] = ArraySeq.empty, areas: ArraySeq[RegionArea] = ArraySeq.empty, waters: ArraySeq[RegionWater] = ArraySeq.empty, rows: ArraySeq[RegionRow] = ArraySeq.empty,
                            spots: ArraySeq[RegionSpot] = ArraySeq.empty, footprints: ArraySeq[GroundShape] = ArraySeq.empty, place: GeoPoint | Null = null) {
  require(square.side == RegionCell.side, s"a cell of a region is ${RegionCell.side} m wide, not ${square.side}")

  /** Each place is in one cell: what stands there, a lamp of a street or a car beside it, belongs to that. */
  def contains(place: GroundPoint): Boolean = square.contains(place.x, place.z)

  /** those of houses that stand in other cells: nothing of this cell stands in them */
  def housesBeside: ArraySeq[GroundShape] = footprints.filterNot(shape => contains(shape.middle))
}


object RegionCell {
  /** metres */
  val side: Double = 500

  /** How much farther than its border a cell knows streets and houses: more than half a wide street, its pavement and the rounding of a corner. */
  val margin: Double = 64

  def at(place: GroundPoint): WorldCell = WorldCell.at(place.x, place.z, side)
}
