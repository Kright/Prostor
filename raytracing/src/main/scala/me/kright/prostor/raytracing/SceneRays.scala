package me.kright.prostor.raytracing

import me.kright.prostor.scene.{Scene, SceneSelection}
import me.kright.prostor.vulkan.struct.GpuUntypedAddress
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanCommandList, VulkanDevice, VulkanFeature}

/** What rays meet in a scene: all things around a viewpoint, before and behind it, in the versions that `select` has chosen. By the thread that
 * selects.
 *
 * On a device without ray queries it makes nothing, and says why in [[refusal]]. */
final class SceneRays(compiler: ShaderCompiler, scene: Scene)(using device: VulkanDevice) extends AutoCloseable {
  /** why there are no rays, null where there are */
  val refusal: String | Null =
    if (device.has(VulkanFeature.RayQuery)) null else s"${device.physical}: no `${VulkanFeature.RayQuery.vulkanName}`"

  private val structures = if (refusal == null) new RayStructures(scene.geometry, compiler) else null

  /** for the next [[follow]] */
  var settings: RaySettings = RaySettings()

  /** After `select` and before the first draw, once for a selection: not called, the frame has no rays and pays nothing. From then on all that is drawn of
   * `seen` by [[RayReflections]] has them, the pictures of mirrors too.
   *
   * @return what `accelerationStructureEXT` takes in the shaders of this list, with places from `origin` of the viewpoint; 0 for no rays: there is
   *         nothing in the scene, `perPixel` is 0, or a [[refusal]] */
  def follow(list: VulkanCommandList, seen: SceneSelection): GpuUntypedAddress = {
    val made = structures
    if (made == null || settings.perPixel == 0 || seen.objectCount == 0) GpuUntypedAddress(0L)
    else {
      if (!seen.isOf(list)) throw new IllegalStateException(s"the list \"${list.label}\" follows a selection of another list, or of one that is submitted or given up")
      list.enterScope("rays")
      val through = try made.follow(list, seen, settings.metres, settings.hasGlass, settings.trianglesAFrame).address finally list.leaveScope()
      val buffers = seen.buffers
      seen.reflections = GpuUntypedAddress(list.write(RayFrame(through, buffers.indices.address, buffers.versions.address,
        settings.perPixel, settings.turns, settings.metres.toFloat, settings.mostRoughness.toFloat, settings.leastShare.toFloat)).bits)
      through
    }
  }

  /** around the viewpoint, by the GPU some frames ago */
  def things: Int = if (structures == null) 0 else structures.things

  /** structures of meshes that are asked for and not built yet */
  def pending: Int = if (structures == null) 0 else structures.bottoms.pending

  /** of all structures with what they are built in */
  def bytes: Long = if (structures == null) 0L else structures.bytes

  override def close(): Unit = if (structures != null) structures.close()
}
