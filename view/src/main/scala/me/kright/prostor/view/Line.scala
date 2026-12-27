package me.kright.prostor.view

import me.kright.gametools.flatarray.FlatDoubleSerializer
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.vulkan.struct.GpuStruct

/** @param rgba of a [[LineColor]], whole */
private[view] final case class Line(from: Pga3dPoint, to: Pga3dPoint, width: Double, rgba: Double) derives FlatDoubleSerializer

/** its ends in metres from the origin of the frame */
private[view] final case class GpuLine(from: Pga3dVector, width: Float, to: Pga3dVector, rgba: Int) derives GpuStruct
