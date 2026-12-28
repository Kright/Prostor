package me.kright.prostor.nature.scatter

import me.kright.prostor.vulkan.struct.GpuStruct

/** Where a wood is seen from, metres in the world.
 *
 * @param end from there on nothing is drawn */
private[nature] final case class ScatterEye(x: Float, z: Float, end: Float) derives GpuStruct
