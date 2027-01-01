package me.kright.prostor.scenery.streets

import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTexture}

/** of the material of the ground
 *
 * @param dryness of [[me.kright.prostor.region.surface.DrySummer]] */
private[streets] final case class GroundOwn(noise: GpuTexture, dryness: Float) derives GpuStruct
