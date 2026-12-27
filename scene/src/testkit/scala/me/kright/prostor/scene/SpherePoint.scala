package me.kright.prostor.scene

import me.kright.gametools.pga3d.Pga3dVector

/** A point of the unit sphere: `u` from 0 to 1 around y, `v` from 0 at the top to 1 at the bottom. */
final case class SpherePoint(u: Double, v: Double) {
  private val around = 2 * Math.PI * u
  private val fromTop = Math.PI * v
  val normal: Pga3dVector = Pga3dVector(Math.sin(fromTop) * Math.sin(around), Math.cos(fromTop), Math.sin(fromTop) * Math.cos(around))
  /** unit, on the sphere, to where u grows */
  val alongU: Pga3dVector = Pga3dVector(Math.cos(around), 0, -Math.sin(around))
  val alongV: Pga3dVector = Pga3dVector(Math.cos(fromTop) * Math.sin(around), -Math.sin(fromTop), Math.cos(fromTop) * Math.cos(around))
}


object SpherePoint {
  def at(normal: Pga3dVector): SpherePoint = {
    val turns = Math.atan2(normal.x, normal.z) / (2 * Math.PI)
    SpherePoint(if (turns < 0) turns + 1 else turns, Math.acos(Math.clamp(normal.y, -1.0, 1.0)) / Math.PI)
  }
}
