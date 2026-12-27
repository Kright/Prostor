package me.kright.prostor.examples.street

import me.kright.prostor.model.Placement

/** A part of a street, straight or bent evenly.
 *
 * @param start  in the middle of the road, looks along it
 * @param length metres of the middle of the road
 * @param turn   radians to the right from its start to its end */
final case class StreetPiece(start: Placement, length: Double, turn: Double = 0) {
  /** of the middle of the road; negative if it bends to the left */
  def radius: Double = length / turn

  /** in the middle of the road so many metres after the start, looks along it */
  def at(along: Double): Placement = {
    if (turn == 0) start * Placement.at(0, 0, along)
    else start * Placement.at(-radius, 0, 0, yaw = along / radius) * Placement.at(radius, 0, 0)
  }

  /** a straight one after this one */
  def straight(length: Double): StreetPiece = StreetPiece(at(this.length), length)

  /** a quarter of a circle to the right after this one */
  def toRight(radius: Double): StreetPiece = StreetPiece(at(length), length = radius * Math.PI / 2, turn = Math.PI / 2)
}
