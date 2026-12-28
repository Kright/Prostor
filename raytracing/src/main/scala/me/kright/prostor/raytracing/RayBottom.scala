package me.kright.prostor.raytracing

import me.kright.prostor.scene.PooledMesh
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanStructure, VulkanTicket}

/** The structure of one lod of a mesh. What changes belongs to [[RayBottoms]].
 *
 * @param sizePlace where the GPU says how small a copy will be, -1 for one that is never copied: its mesh [[PooledMesh.mayChange]] */
private[raytracing] final class RayBottom(val mesh: PooledMesh, val lod: Int, var structure: VulkanStructure, val sizePlace: Int) {
  /** what `structure` is a copy of, until the list that copies is submitted */
  var copiedFrom: VulkanStructure | Null = null
  /** the list that builds or copies, until it is submitted or given up */
  var recordedBy: VulkanCommandList | Null = null
  /** once it is submitted */
  var builtWith: VulkanTicket = VulkanTicket.done

  /** the [[PooledMesh.vertexChanges]] it was built or refitted with, -1 if that is not sure */
  var vertexChanges = -1L

  /** the finest version that it stands for: [[lod]] itself, or 0 while the finer ones are not there and it is drawn for them */
  var firstLod: Int = lod

  /** when it was told last that things may be drawn in it now, by [[RayStructures.time]] */
  var toldAt = 0

  def isCopied: Boolean = sizePlace >= 0

  /** in the chain of all lods */
  def firstVersion: Int = mesh.firstVersion + lod

  /** in the chain of this lod alone; for the last lod it is [[firstVersion]] */
  def secondVersion: Int = mesh.chainOf(lod)
}
