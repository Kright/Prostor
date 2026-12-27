package me.kright.prostor.scene.cull

import me.kright.prostor.vulkan.struct.GpuStruct

/** Up to [[MeshletBatch.size]] pieces of an object that follow one another, a group of a shader.
 *
 * @param slot    of the object
 * @param version the number of a [[me.kright.prostor.scene.LodVersion]]; 0: there is no batch at this place
 * @param first   the place of the first batch of this object, others follow it */
private[scene] final case class MeshletBatch(slot: Int, version: Int, first: Int) derives GpuStruct


private[scene] object MeshletBatch {
  inline val size = 64
  /** every other piece is seen at worst */
  inline val mostRuns = size / 2

  def countFor(meshlets: Int): Int = Math.ceilDiv(meshlets, size)

  /** for a limit that a program gives */
  def roomFor(meshlets: Int): Int = {
    if (meshlets < 0 || meshlets > most) throw new IllegalArgumentException(s"a scene with room for $meshlets meshlets that a set of views sees: 0 to $most are possible")
    countFor(meshlets)
  }

  /** a command for every other of them is 5 GB by then */
  private inline val most = 1 << 24
}
