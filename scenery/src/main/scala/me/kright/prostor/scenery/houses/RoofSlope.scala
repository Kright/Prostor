package me.kright.prostor.scenery.houses

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.region.{GroundPoint, HouseFace}

/** A flat face of a roof as a sheet: u along its eaves to the right, for who looks at it, v up the slope, both from its lower left corner, metres. */
final class RoofSlope(val face: HouseFace) {
  private val axes = new FaceAxes(face.normal)
  private val origin = face.corners(0)
  private val us = Array.tabulate(face.corners.size)(i => axes.along(face.corners(i) - origin))
  private val vs = Array.tabulate(face.corners.size)(i => axes.up(face.corners(i) - origin))
  private val (left, low) = (us.min, vs.min)
  val width: Double = us.max - left
  val length: Double = vs.max - low
  val highest: Double = (0 until face.corners.size).map(face.corners(_).y).max

  /** of the angle to the ground */
  val sine: Double = Math.sqrt(Math.max(1 - face.normal.y * face.normal.y, 0))
  /** metres up for one inwards */
  val steepness: Double = sine / face.normal.y

  /** along the eaves, of unit length */
  val along: GroundPoint = GroundPoint(axes.right.x, axes.right.z)
  /** level and of unit length, to where the slope goes up */
  val inwards: Pga3dVector = Pga3dVector(-face.normal.x, 0, -face.normal.z) * (1 / Math.max(sine, 1e-6))

  def at(u: Double, v: Double): Pga3dPoint = origin + axes.right * (u + left) + axes.upwards * (v + low)

  /** by shares of its width and length; it may lie beside the face */
  def somewhere(u: Double, v: Double): GroundPoint = {
    val point = at(u * width, v * length)
    GroundPoint(point.x, point.z)
  }

  /** with so much of the face to each side of it */
  def isWithin(u: Double, v: Double, margin: Double): Boolean =
    contains(u + left - margin, v + low) && contains(u + left + margin, v + low) && contains(u + left, v + low - margin) && contains(u + left, v + low + margin)

  /** whether a box stands whole on a level one */
  def holds(at: GroundPoint, way: GroundPoint, long: Double, wide: Double): Boolean = {
    val corners = for (a <- Array(-0.5, 0.0, 0.5); b <- Array(-0.5, 0.0, 0.5)) yield at + way * (a * long) + way.right * (b * wide)
    corners.forall { corner =>
      val off = Pga3dVector(corner.x - origin.x, 0, corner.z - origin.z)
      contains(axes.along(off), axes.up(off))
    }
  }

  /** by its triangles, for a face may have holes */
  private def contains(u: Double, v: Double): Boolean = {
    def side(a: Int, b: Int): Double = (us(b) - us(a)) * (v - vs(a)) - (vs(b) - vs(a)) * (u - us(a))

    face.triangles.indices.by(3).exists { t =>
      val (a, b, c) = (face.triangles(t), face.triangles(t + 1), face.triangles(t + 2))
      side(a, b) >= 0 && side(b, c) >= 0 && side(c, a) >= 0
    }
  }
}
