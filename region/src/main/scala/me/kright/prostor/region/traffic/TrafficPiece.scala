package me.kright.prostor.region.traffic

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.region.{DeckPoint, GroundPoint, Street}

/** Of a street from one node of the map to the next.
 *
 * @param sunk metres of its wheels under the ground beside it, or under the deck
 * @param speed m/s on a straight
 * @param deck that it goes over from `a` to `b`, empty where it is on the ground */
final class TrafficPiece(val street: Street, val from: Long, val to: Long, val a: GroundPoint, val b: GroundPoint, val lanes: StreetLanes, val sunk: Double, val speed: Double, val deck: FlatArray[DeckPoint]) {
  var isUsed = false

  def other(node: Long): Long = if (node == from) to else from

  def length: Double = (b - a).length

  def metresTo(place: GroundPoint): Double = (place - place.nearestOn(a, b)).length

  def deckHeight(place: GroundPoint): Double = {
    val along = place.shareOn(a, b) * length
    def alongOf(i: Int): Double = (deck(i).place - a).length
    var i = 0
    while (i < deck.size - 2 && alongOf(i + 1) < along) i += 1
    val (from, to) = (alongOf(i), alongOf(i + 1))
    deck(i).y + (deck(i + 1).y - deck(i).y) * Math.clamp((along - from) / Math.max(to - from, 1e-9), 0.0, 1.0)
  }

  /** cars may go through here from `node` */
  def leavesFrom(node: Long): Boolean = node == from || !street.isOneWay

  /** the lanes of this one go on in the other over a node that both have */
  def goesOnIn(other: TrafficPiece): Boolean = {
    val isSameWay = (to == other.from) || (from == other.to)
    val (ahead, back) = if (isSameWay) (other.lanes.forward, other.lanes.backward) else (other.lanes.backward, other.lanes.forward)
    street.isOneWay == other.street.isOneWay && (isSameWay || !street.isOneWay) && street.kind == other.street.kind && lanes.forward.length == ahead.length && lanes.backward.length == back.length
  }
}
