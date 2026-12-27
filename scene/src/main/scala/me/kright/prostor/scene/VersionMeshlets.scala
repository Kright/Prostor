package me.kright.prostor.scene

import me.kright.prostor.vulkan.struct.GpuStruct

/** Where the pieces of a [[LodVersion]] lie, for a version that is drawn whole there are none.
 *
 * @param firstWord of the `MeshletStream` in the words of the pool */
final case class VersionMeshlets(firstWord: Int, count: Int) derives GpuStruct, CanEqual


object VersionMeshlets {
  val none: VersionMeshlets = VersionMeshlets(0, 0)
}
