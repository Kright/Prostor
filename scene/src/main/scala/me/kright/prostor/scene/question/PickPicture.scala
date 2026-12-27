package me.kright.prostor.scene.question

import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{HdrPicture, ViewGroup}
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** What a [[ScenePick]] is drawn into: a few pixels of a display, each of them [[PickPicture.texelsOfPixel]] texels wide and high, in layers from front to back. */
private[scene] final class PickPicture(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  /** for its depth, its colour is not drawn into */
  val picture: HdrPicture = scope.addOrCloseScope(new HdrPicture("scene/pick", PickPicture.side, PickPicture.side, samples = 1))
  /** a texel is a place, in metres from the origin of the frame, and [[ScenePickData.objectOf]] */
  val layers: ArraySeq[VulkanImage] = ArraySeq.tabulate(PickPicture.mostLayers) { layer =>
    scope.addOrCloseScope(new VulkanImage(VulkanImageInfo(s"scene/pick/layer $layer", PickPicture.format, PickPicture.side, PickPicture.side, target = true)))
  }
  val passes: ArraySeq[VulkanRenderPass] = layers.map { layer =>
    new VulkanRenderPass("pick", ArraySeq(VulkanAttachment(layer.whole, VulkanLoad.Clear(0f, 0f, 0f, 0f))), VulkanAttachment(picture.depth.whole, VulkanLoad.ClearDepth(0f)))
  }
  val readbacks: ArraySeq[VulkanReadback] = layers.map(layer => scope.addOrCloseScope(new VulkanReadback(layer.label, PickPicture.bytesOfLayer)))

  override def close(): Unit = scope.close()
}


private[scene] object PickPicture {
  /** of the pixel that is asked about, on each side */
  inline val pixelsAround = 4
  /** One lies in the middle of the pixel, where [[me.kright.prostor.view.SeenPixel]] has its place; and they are closer than the samples of a pixel: what one of those shows is found. */
  inline val texelsOfPixel = 5
  inline val mostLayers = 4
  inline val side = (2 * pixelsAround + 1) * texelsOfPixel
  inline val floatsOfTexel = 4
  private inline val bytesOfLayer = side * side * floatsOfTexel * 4
  private val format = VulkanFormat.Rgba32Float

  val formats: VulkanTargetFormats = VulkanTargetFormats(ArraySeq(format), HdrPicture.depthFormat)

  /** Those within [[pixelsAround]], from the middle outwards: the number, row after row, and how far it is from the pixel in the middle, 0 in it. */
  val nearestTexels: ArraySeq[(number: Int, pixels: Double)] = {
    def fromMiddle(texel: Int): Double = (texel - side / 2).toDouble / texelsOfPixel
    def fromPixel(texel: Int): Double = Math.max(Math.abs(fromMiddle(texel)) - 0.5, 0.0)

    val texels = for (row <- 0 until side; column <- 0 until side) yield {
      (aside = Math.hypot(fromMiddle(column), fromMiddle(row)), number = row * side + column, pixels = Math.hypot(fromPixel(column), fromPixel(row)))
    }
    texels.filter(_.pixels <= pixelsAround).sortBy(_.aside).map(texel => (number = texel.number, pixels = texel.pixels)).to(ArraySeq)
  }

  /** what the first camera of `group` sees around a pixel of the picture, beyond the edges of the group too */
  def around(group: ViewGroup, x: Int, y: Int): ViewGroup = {
    val camera = group.cameras(0)
    val window = camera.window
    val (acrossPixel, upPixel) = (window.width / group.width, window.height / group.height)
    val left = window.left + (x - group.x - pixelsAround) * acrossPixel
    val top = window.top - (y - group.y - pixelsAround) * upPixel
    val pixels = 2 * pixelsAround + 1
    ViewGroup(camera.copy(window = Pga3dViewWindow(left = left, right = left + pixels * acrossPixel, bottom = top - pixels * upPixel, top = top)), x = 0, y = 0, side, side)
  }
}
