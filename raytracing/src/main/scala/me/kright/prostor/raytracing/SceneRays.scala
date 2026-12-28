package me.kright.prostor.raytracing

import me.kright.prostor.scene.{Scene, SceneSelection}
import me.kright.prostor.vulkan.struct.GpuUntypedAddress
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanCommandList, VulkanDevice, VulkanFeature}

/** What rays meet in a scene: all things around a viewpoint, before and behind it, in the versions that `select` has chosen. While it is there and `perPixel` is not 0,
 * `select` chooses among the versions that have a structure: a thing stays in the one it is drawn in until that of the next one is built. By the thread that selects; one for a scene.
 *
 * On a device without ray queries it makes nothing, and says why in [[refusal]]. */
final class SceneRays(compiler: ShaderCompiler, scene: Scene)(using device: VulkanDevice) extends AutoCloseable {
  /** why there are no rays, null where there are */
  val refusal: String | Null =
    if (device.has(VulkanFeature.RayQuery)) null else s"${device.physical}: no `${VulkanFeature.RayQuery.vulkanName}`"

  /** for the next `select` */
  var settings: RaySettings = RaySettings()

  private[raytracing] val structures = if (refusal == null) new RayStructures(scene.geometry, compiler, () => settings) else null
  if (structures != null) scene.ready = structures

  /** After `select` and before the first draw, once for a selection: not called, the frame has no rays. From then on all that is drawn of
   * `seen` by [[RayReflections]] has them, the pictures of mirrors too.
   *
   * @return what `accelerationStructureEXT` takes in the shaders of this list, with places from `origin` of the viewpoint; 0 for no rays: there is
   *         nothing in the scene, `perPixel` is 0, there is a [[refusal]], or the first structures are not all built: then all mirror the sky */
  def follow(list: VulkanCommandList, seen: SceneSelection): GpuUntypedAddress = {
    val made = structures
    if (made == null || made.used.perPixel == 0 || seen.objectCount == 0) GpuUntypedAddress(0L)
    else {
      if (!seen.isOf(list)) throw new IllegalStateException(s"the list \"${list.label}\" follows a selection of another list, or of one that is submitted or given up")
      list.enterScope("rays")
      val through = try made.follow(list, seen).address finally list.leaveScope()
      val (used, buffers) = (made.used, seen.buffers)
      // the shaders are those with rays from the first frame on: no pixel is worth one while most of the world is missing
      val leastShare = if (made.isBeginning) Float.MaxValue else used.leastShare.toFloat
      seen.reflections = GpuUntypedAddress(list.write(RayFrame(through, buffers.indices.address, buffers.versions.address,
        used.perPixel, used.turns, used.metres.toFloat, used.mostRoughness.toFloat, leastShare)).bits)
      if (made.isBeginning) GpuUntypedAddress(0L) else through
    }
  }

  /** around the viewpoint, by the GPU some frames ago */
  def things: Int = if (structures == null) 0 else structures.things

  /** Structures of meshes that are asked for and not built yet, by the GPU some frames ago; 1 at least until the first ones are all there. */
  def pending: Int = if (structures == null) 0 else structures.pending

  /** of all structures with what they are built in */
  def bytes: Long = if (structures == null) 0L else structures.bytes

  override def close(): Unit = if (structures != null) {
    if (scene.ready eq structures) scene.ready = null
    structures.close()
  }
}
