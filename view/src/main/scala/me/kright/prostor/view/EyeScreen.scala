package me.kright.prostor.view

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.vulkan.struct.GpuStruct

/** One display before one eye, its rectangle of the picture. The axes are those of [[EyeField]]: to the right, up, ahead.
 *
 * A pixel is seen along `ray + pixel.x * rayX + pixel.y * rayY`, 1 m along the axis of the display. The other three are the reverse of it:
 * products of a direction with `toX` and `toY` are the place in pixels times the one with `toAxis`, which is above 0 before the display.
 *
 * @param limit the brightest it shows, as a picture stores it */
final case class EyeScreen(ray: Pga3dVector, x: Int,
                           rayX: Pga3dVector, y: Int,
                           rayY: Pga3dVector, width: Int,
                           toX: Pga3dVector, height: Int,
                           toY: Pga3dVector, layer: Int,
                           toAxis: Pga3dVector, limit: Float) derives GpuStruct {
  /** of a pixel at the axis */
  def pixelSteradians: Double = Pga3dVector.crossRightHanded(rayX, rayY).norm

  /** from the corner of the display, 0 to 1 */
  def rayAt(shareX: Double, shareY: Double): Pga3dVector = ray + rayX * (x + shareX * width) + rayY * (y + shareY * height)
}


object EyeScreen {
  /** @param toEye of a direction in the world, into the axes of the eye */
  def apply(group: ViewGroup, layer: Int, toEye: Pga3dVector => Pga3dVector): EyeScreen = {
    val view = GpuView(group, layer, origin = Pga3dPoint(0, 0, 0), scale = 1)
    val (ray, rayX, rayY) = (toEye(view.ray), toEye(view.rayX), toEye(view.rayY))
    val (toX, toY, toAxis) = (Pga3dVector.crossRightHanded(rayY, ray), Pga3dVector.crossRightHanded(ray, rayX), Pga3dVector.crossRightHanded(rayX, rayY))
    val whole = ray antiDotI toAxis
    EyeScreen(ray, group.x, rayX, group.y, rayY, group.width, toX / whole, group.height, toY / whole, layer, toAxis / whole, limit = HdrPicture.white.toFloat)
  }
}
