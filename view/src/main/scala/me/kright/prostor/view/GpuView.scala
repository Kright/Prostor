package me.kright.prostor.view

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.GpuPlaces.{toPoint, wholeMetres}
import me.kright.prostor.vulkan.struct.{GpuStruct, IVec3, Mat4}

/**
 * A camera as shaders read it; `clip` and `eye` count metres from `origin`.
 *
 * A pixel looks along `ray + gl_FragCoord.x * rayX + gl_FragCoord.y * rayY`, one metre along the axis of the view.
 *
 * @param scale what turns cd/m² into the texels of the picture
 * @param begins as in [[Camera]]
 * @param near  over the depth of a pixel with `far` added it is the metres along the axis of the view: `placeAt` of GLSL
 * @param far   0, but for a view from afar: `depthOfFar` of [[Camera]]
 * @param shift 1, but for a view from afar: what is drawn nearer than it is by a share of its distance, is so by this part of the share */
final case class GpuView(clip: Mat4,
                         origin: IVec3, scale: Float,
                         eye: Pga3dVector, near: Float,
                         ray: Pga3dVector, begins: Float,
                         rayX: Pga3dVector, far: Float,
                         rayY: Pga3dVector, shift: Float) derives GpuStruct


object GpuView {
  /** @param layer the camera of the group
   *  @param origin of the [[Viewpoint]] */
  def apply(group: ViewGroup, layer: Int, origin: Pga3dPoint, scale: Double): GpuView = {
    val metres = origin.wholeMetres
    require(metres.toPoint == origin, s"the origin of a frame is in whole metres, within 2^31 of zero: $origin")

    val camera = group.cameras(layer)
    val topLeft = camera.towards(0, 0)
    val rayX = (camera.towards(1, 0) - topLeft) / group.width
    val rayY = (camera.towards(0, 1) - topLeft) / group.height
    GpuView(
      clip = Mat4(camera.toClip(origin)),
      origin = metres, scale = scale.toFloat,
      eye = camera.eye - origin, near = camera.near.toFloat,
      ray = topLeft - rayX * group.x - rayY * group.y, begins = camera.begins.toFloat,
      rayX = rayX, far = camera.depthOfFar.toFloat,
      rayY = rayY, shift = (if (camera.far.isInfinite) 1 else 1 - 2 * camera.begins / (camera.near + camera.far)).toFloat)
  }
}
