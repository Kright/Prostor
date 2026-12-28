package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.Placement

import scala.collection.immutable.ArraySeq

/** The wings, the tail and the fin across their length. Metres; the nose is along +z, the left along +x. */
object PlaneShape {
  val span = 4.8
  /** from where to where along the wing */
  val aileron: (from: Double, to: Double) = (2.1, 3.7)
  /** what is nearer to the middle would meet the rudder */
  val elevator: (from: Double, to: Double) = (0.2, 1.55)
  /** above the root of the fin: over the body and the elevators */
  val rudder: (from: Double, to: Double) = (0.18, 1.2)

  private val up = Pga3dVector(0, 1, 0)

  /** @param x from the middle, below 0 to the right */
  def wing(x: Double): WingSection = {
    val far = Math.abs(x)
    WingSection(Pga3dPoint(x, -0.28 + 0.09 * far, 0.55 - 0.03 * far), chord = 1.62 - 0.13 * far, thickness = 0.2 - 0.026 * far, up)
  }

  /** at the end of a wing at rest
   *
   * @param side 1 is the left, -1 the right */
  def tipLight(side: Int): Placement = Placement.at(side * 4.82, 0.15, 0.4)

  /** in the front edge of the left wing: nearer to the middle it would light the propeller. 5 degrees down, to the ground ahead */
  val headlight: Placement = {
    val section = wing(1.6)
    val edge = section.at + Pga3dVector(0, 0, 0.25 * section.chord)
    Placement.looking(edge, edge + Pga3dVector(0, -0.09, 1))
  }

  /** where a wheel hangs in the air */
  def hub(side: Int): Pga3dPoint = Pga3dPoint(side * 1.05, -1.05, 0.95)
  /** of a leg, in the wing */
  def legTop(side: Int): Pga3dPoint = Pga3dPoint(side * 0.75, -0.25, 0.85)
  val wheelRadius = 0.24
  val tailHub: Pga3dPoint = Pga3dPoint(0, -0.02, -3.3)
  val tailWheelRadius = 0.12

  /** radians, the nose up, on all its wheels */
  val standing: Double = Math.atan2((tailHub.y - tailWheelRadius) - (hub(1).y - wheelRadius), hub(1).z - tailHub.z)

  /** what meets the ground beside the wheels: the tips of the wings and of the tail, the propeller, the belly, the canopy, the fin */
  val ends: ArraySeq[Pga3dPoint] = ArraySeq(Pga3dPoint(4.8, 0.13, 0.4), Pga3dPoint(-4.8, 0.13, 0.4), Pga3dPoint(1.6, 0.42, -3.6), Pga3dPoint(-1.6, 0.42, -3.6),
    Pga3dPoint(0, -0.98, 2.62), Pga3dPoint(0.85, -0.49, 2.62), Pga3dPoint(-0.85, -0.49, 2.62), Pga3dPoint(0, -0.52, 0), Pga3dPoint(0, 0.2, -3.7), Pga3dPoint(0, 1.14, -0.5), Pga3dPoint(0, 1.6, -3.8))

  def tail(x: Double): WingSection = {
    val far = Math.abs(x)
    WingSection(Pga3dPoint(x, 0.42, -3.15 - 0.12 * far), chord = 0.95 - 0.22 * far, thickness = 0.07, up)
  }

  /** @param y above its root */
  def fin(y: Double): WingSection =
    WingSection(Pga3dPoint(0, 0.4 + y, -3.1 - 0.35 * y), chord = 1.1 - 0.42 * y, thickness = 0.07, Pga3dVector(1, 0, 0))
}
