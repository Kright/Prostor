package me.kright.prostor.scene.cull

import me.kright.prostor.vulkan.struct.GpuStruct

/** @param first   of the batches of its objects
 * @param room    how many there may be; 0 for a bucket that is drawn whole
 * @param hasCone what is turned away is not seen: its materials have one side */
private[scene] final case class MeshletBucket(first: Int, room: Int, hasCone: Int) derives GpuStruct
