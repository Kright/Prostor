package me.kright.prostor.nature.stone

import me.kright.prostor.model.LinearColor
import me.kright.prostor.nature.GroundView
import me.kright.prostor.nature.scatter.ScatterEye
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuTexture, Pad}

/** the parameters of the material of stones
 *
 * @param ground    for the darkness of a wood, if `isShaded`
 * @param isThinned 0 until `eye` is told
 * @param isShaded  0 without a `ground` */
private[nature] final case class StoneOwn(eye: GpuAddress[ScatterEye], ground: GpuAddress[GroundView], rock: LinearColor, isThinned: Int, moss: LinearColor, isShaded: Int, rockMap: GpuTexture, pad: Pad[12] = Pad()) derives GpuStruct
