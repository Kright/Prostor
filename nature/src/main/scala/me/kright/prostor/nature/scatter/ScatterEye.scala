package me.kright.prostor.nature.scatter

import me.kright.prostor.vulkan.struct.GpuStruct

/** Where a wood is seen from, metres in the world.
 *
 * @param end      from there on nothing is drawn
 * @param isMarked 1 if scales are [[Thinning.marked]] */
private[nature] final case class ScatterEye(x: Float, z: Float, end: Float, isMarked: Int) derives GpuStruct
