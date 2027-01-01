package me.kright.prostor.region.surface

import me.kright.prostor.region.{BridgeDeck, GroundPlan, RegionCell}

import scala.collection.immutable.ArraySeq

/** All that carries in a cell: the ground and the bridges over it. What is drawn and what physics are told come from here.
 *
 * @param isNear as one sees it who stands there: with kerbs and railings */
final class CellSurface(cell: RegionCell, isNear: Boolean) {
  val decks: ArraySeq[BridgeDeck] = BridgeDeck.of(cell).filterNot(_.isEmpty)
  val plan: GroundPlan = GroundPlan.of(cell, isCoarse = !isNear, decks)
  val ground: CellGround = new CellGround(plan, hasKerbs = isNear, decks, deck = null)
  val bridges: ArraySeq[BridgeSheet] = decks.map(deck => new BridgeSheet(GroundPlan.of(deck, isCoarse = !isNear), deck, decks, isNear))
}
