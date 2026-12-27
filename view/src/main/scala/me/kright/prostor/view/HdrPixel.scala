package me.kright.prostor.view

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice}

import java.lang.foreign.{MemorySegment, ValueLayout}

/** A pixel of a picture on its way to the CPU: [[HdrPicture.pixel]]. It makes images of its own: a tool for some pixels, not for all. */
final class HdrPixel private[view](list: VulkanCommandList, picture: HdrPicture, group: ViewGroup, x: Int, y: Int, layer: Int)
                                   (using VulkanDevice) extends AutoCloseable {
  private given CanEqual[MemorySegment | Null, Null] = CanEqual.derived

  private val camera = group.cameras(layer)
  private val scale = picture.scale
  private val scope = new CloseableScope
  private val color = scope.addOrCloseScope(new TexelReadback(list, s"${picture.label}/pixel/color", picture.resolved, x, y, layer))
  private val depth = scope.addOrCloseScope(new TexelReadback(list, s"${picture.label}/pixel/depth", picture.resolvedDepth, x, y, layer))

  /** never waits; null until the list is done */
  def ready: SeenPixel | Null = {
    val ofColor = color.readback.ready
    val ofDepth = depth.readback.ready
    if (ofColor == null || ofDepth == null) null else seen(ofColor, ofDepth)
  }

  def await(): SeenPixel = seen(color.readback.await(), depth.readback.await())

  override def close(): Unit = scope.close()

  private def seen(ofColor: MemorySegment, ofDepth: MemorySegment): SeenPixel = {
    val radiance = HdrTexel.radiance(ofColor, index = 0, picture.colorFormat, scale)
    val nearness = ofDepth.get(ValueLayout.JAVA_FLOAT, 0)
    if (nearness == 0f) SeenPixel(radiance, distance = Double.PositiveInfinity, place = null)
    else {
      val fromEye: Pga3dVector = camera.towards((x + 0.5 - group.x) / group.width, (y + 0.5 - group.y) / group.height) * (camera.near / (nearness + camera.depthOfFar))
      SeenPixel(radiance, distance = if (camera.far.isInfinite) fromEye.norm else fromEye.norm - camera.begins, place = camera.eye + fromEye)
    }
  }
}
