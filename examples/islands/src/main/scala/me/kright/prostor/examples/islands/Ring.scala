package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.Placement

/** @param axis the way of the race through it, level */
final case class Ring(center: Pga3dPoint, axis: Pga3dVector) {
  val placement: Placement = Placement.looking(center, center + axis)

  /** metres before it, less than zero behind */
  def distance(point: Pga3dPoint): Double = (center - point).antiDotI(axis)

  /** from either side, once for each way through: a plane that has stopped in the ring counts when it leaves on the other side */
  def isPassed(from: Pga3dPoint, to: Pga3dPoint): Boolean = {
    val (before, after) = (distance(from), distance(to))
    (before > 0) != (after > 0) && (from + (to - from) * (before / (before - after)) - center).norm < Ring.radius
  }
}


object Ring {
  val radius = 18.0
}
