package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatDoubleSerializer
import me.kright.gametools.pga3d.Pga3dPoint

/** Of the middle of a deck.
 *
 * @param y        of what cars and people stand on, but for the kerb
 * @param toGround metres along the bridge to where it leaves the ground, 0 there
 * @param along    metres from the beginning of its [[BridgeSpan]] */
final case class DeckPoint(x: Double, y: Double, z: Double, toGround: Double, along: Double) derives CanEqual, FlatDoubleSerializer {
  def place: GroundPoint = GroundPoint(x, z)

  def point: Pga3dPoint = Pga3dPoint(x, y, z)

  def +(other: DeckPoint): DeckPoint = DeckPoint(x + other.x, y + other.y, z + other.z, toGround + other.toGround, along + other.along)

  def *(factor: Double): DeckPoint = DeckPoint(x * factor, y * factor, z * factor, toGround * factor, along * factor)
}
