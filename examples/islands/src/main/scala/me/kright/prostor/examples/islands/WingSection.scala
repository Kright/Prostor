package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

import scala.collection.immutable.ArraySeq

/** The outline of a wing, its nose towards +z; the edge at the back is sharp, for its point is there twice.
 *
 * @param at    a quarter of the chord behind the nose
 * @param chord metres from the nose to the edge
 * @param up    which way it is thick */
final case class WingSection(at: Pga3dPoint, chord: Double, thickness: Double, up: Pga3dVector) {
  def whole: ArraySeq[Pga3dPoint] =
    outline((0.25, 0.0), (0.2, 0.55), (0.05, 0.95), (-0.15, 0.9), (-0.45, 0.45), (-0.75, 0.0), (-0.75, 0.0), (-0.45, -0.25), (-0.15, -0.45), (0.05, -0.5), (0.2, -0.35))

  /** as far as the [[hinge]], cut there */
  def fixed: ArraySeq[Pga3dPoint] =
    outline((0.25, 0.0), (0.2, 0.55), (0.05, 0.95), (-0.15, 0.9), (-0.45, 0.45), (-0.45, 0.45), (-0.45, -0.25), (-0.45, -0.25), (-0.15, -0.45), (0.05, -0.5), (0.2, -0.35))

  /** What turns about the [[hinge]]. Round before it, inside of what is [[fixed]], so however it is turned no gap is seen. */
  def moving: ArraySeq[Pga3dPoint] = {
    val radius = 0.35 * thickness
    def round(degrees: Int*): Seq[Pga3dPoint] =
      degrees.map(Math.toRadians(_)).map(angle => hinge + Pga3dVector(0, 0, radius * Math.cos(angle)) + up * (radius * Math.sin(angle)))
    ArraySeq.from(round(0, 30, 60, 90) ++ outline((-0.75, 0.0), (-0.75, 0.0)) ++ round(-90, -60, -30))
  }

  /** in the midst between both sides */
  def hinge: Pga3dPoint = place(-0.45, 0.1)

  private def outline(places: (Double, Double)*): ArraySeq[Pga3dPoint] = places.map(place).to(ArraySeq)

  private def place(along: Double, high: Double): Pga3dPoint = at + Pga3dVector(0, 0, along * chord) + up * (high * thickness)
}
