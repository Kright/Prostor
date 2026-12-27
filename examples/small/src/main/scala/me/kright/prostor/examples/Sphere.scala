package me.kright.prostor.examples

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.GpuPlaces.*
import me.kright.prostor.view.Radiance
import me.kright.prostor.vulkan.struct.{GpuStruct, IVec3, Pad}

/** @param color the share of light it returns */
final case class Sphere(center: Pga3dPoint, radius: Double, color: Radiance, roughness: Double, isMetal: Boolean = false) {
  def record: SphereRecord = SphereRecord(center.wholeMetres, radius.toFloat, center.insideMetre, roughness.toFloat, color, if (isMetal) 1f else 0f)
}


final case class SphereRecord(metres: IVec3, radius: Float, inside: Pga3dVector, roughness: Float, color: Radiance, metallic: Float) derives GpuStruct
