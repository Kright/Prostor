package me.kright.prostor.scene

import me.kright.prostor.vulkan.struct.GpuStruct

/** A version of a mesh as an indirect draw needs it. A chain of them ends with a [[LodVersion.endOf]].
 *
 * @param error a share of the radius of the mesh, so it holds for an object of any scale */
final case class LodVersion(error: Float, firstIndex: Int, indexCount: Int, vertexOffset: Int) derives GpuStruct, CanEqual


object LodVersion {
  /** no rule comes to it, for its error is infinite, and nothing is drawn by it */
  val end: LodVersion = endOf(last = 0, finest = 0)

  /** An end that tells which version of the mesh stands before it, for a [[SceneView]].
   *
   * @param finest that is loaded and drawn in place of finer ones */
  def endOf(last: Int, finest: Int): LodVersion = LodVersion(Float.PositiveInfinity, firstIndex = finest, indexCount = 0, vertexOffset = last)
}
