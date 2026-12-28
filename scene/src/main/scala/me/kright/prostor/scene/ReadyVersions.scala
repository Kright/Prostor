package me.kright.prostor.scene

import me.kright.prostor.scene.cull.{ReadyVersionsFrame, VersionMade}
import me.kright.prostor.vulkan.struct.GpuAddress
import me.kright.prostor.vulkan.{VulkanBuffer, VulkanCommandList}

/** For a module that has to make something of a version of a mesh before it is drawn, a structure for rays: `select` asks it which versions are ready, chooses among
 * those alone, and tells it which are wanted. `DESIGN.md`, "Versions that are ready". */
private[prostor] trait ReadyVersions {
  /** Once the scene is in `list` and before versions are chosen: what is made in it is ready in it.
   *
   * @param isFrame false for a question, which sees what the frames see: nothing is made, and nobody is told what it wants
   * @return 0 where any version may be drawn and none is asked for */
  def prepare(list: VulkanCommandList, seen: SceneSelection, isFrame: Boolean): GpuAddress[ReadyVersionsFrame]

  /** by the number of a version; this and the next two are those of the last [[prepare]] */
  def made: VulkanBuffer[VersionMade]

  /** by the number of a version, when it was drawn or wanted last: [[me.kright.prostor.scene.cull.WantedVersions.stampsATime]] */
  def stamps: VulkanBuffer[Int]

  /** as [[me.kright.prostor.scene.cull.WantedVersions]] reads it */
  def wanted: VulkanBuffer[Int]

  /** `list` has written [[stamps]] and [[wanted]] */
  def heard(list: VulkanCommandList): Unit

  /** Meshes whose things may be drawn in another version from the last [[prepare]] for a frame on though neither they nor the eye have moved: one was made that they waited for. */
  def changed: java.util.Set[PooledMesh]

  /** from the eye to the sphere of a thing: what is farther is drawn in any version */
  def metres: Double

  /** selections of frames so far */
  def time: Int

  /** Whether all that is wanted of `node` and what is below it is made, as far as any answer tells of a selection after `since`. */
  def isReady(node: SceneNode, since: Int): Boolean
}
