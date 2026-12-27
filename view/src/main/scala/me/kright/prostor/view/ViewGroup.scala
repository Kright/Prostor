package me.kright.prostor.view

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.GpuAddress

import scala.collection.immutable.ArraySeq

/** What is drawn at once into one rectangle of a picture, in pixels from its top left corner: camera `i` into layer `i`. */
final case class ViewGroup(cameras: ArraySeq[Camera], x: Int, y: Int, width: Int, height: Int) derives CanEqual {
  require(cameras.nonEmpty, "a ViewGroup without a camera")
  require(width > 0 && height > 0, s"a ViewGroup of $width x $height pixels: nothing is drawn for a window without an area")

  /** the angle of the finest pixel where the axis of its camera passes, radians */
  def pixelAngle: Double = cameras.map(camera => Math.min(camera.window.width / width, camera.window.height / height)).min

  /** seen by the same cameras, with so many pixels more on each side */
  def widened(left: Int, top: Int, right: Int, bottom: Int): ViewGroup = ViewGroup(
    cameras.map { camera =>
      val window = camera.window
      val (acrossPixel, upPixel) = (window.width / width, window.height / height)
      camera.copy(window = Pga3dViewWindow(
        left = window.left - left * acrossPixel,
        right = window.right + right * acrossPixel,
        bottom = window.bottom - bottom * upPixel,
        top = window.top + top * upPixel))
    }, x - left, y - top, width + left + right, height + top + bottom)

  def contains(pixelX: Int, pixelY: Int): Boolean = pixelX >= x && pixelX < x + width && pixelY >= y && pixelY < y + height

  /** The cameras as the shaders of `list` read them: `views.at[gl_ViewIndex]`.
   *
   * @param origin of the [[Viewpoint]]
   * @param picture what is drawn into; its exposure is set already */
  def write(list: VulkanCommandList, origin: Pga3dPoint, picture: HdrPicture): GpuAddress[GpuView] = {
    requireIn(picture)
    list.write(cameras.size)(layer => GpuView(this, layer, origin, picture.scale))
  }

  private[view] def requireIn(picture: HdrPicture): Unit = {
    require(x >= 0 && y >= 0 && x + width <= picture.width && y + height <= picture.height,
      s"the rectangle $rectangle is not inside ${picture.label} of ${picture.width}x${picture.height}")
    require(cameras.size == picture.layers,
      s"a ViewGroup of ${cameras.size} cameras for ${picture.label} of ${picture.layers} layers: camera i is drawn into layer i")
  }

  private[view] def rectangle: String = s"${width}x$height at $x, $y"
}


object ViewGroup {
  def apply(camera: Camera, x: Int, y: Int, width: Int, height: Int): ViewGroup = ViewGroup(ArraySeq(camera), x, y, width, height)
}
