package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.Illuminance
import me.kright.prostor.vulkan.struct.{GpuStruct, Pad}

/** a [[Star]] on the GPU */
private[sky] final case class SkyStar(towards: Pga3dVector, pad0: Pad[4], light: Illuminance, pad1: Pad[4]) derives GpuStruct


private[sky] object SkyStar {
  inline def apply(star: Star): SkyStar = SkyStar(star.towards, Pad(), star.light, Pad())
}
