package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.ViewGroup
import me.kright.prostor.vulkan.struct.{GpuStruct, Pad}

/**
 * Where on a floor the pixels of a display look. For a pixel `(px, py)` of the picture `at = middle + (px - middleX) * across + (py - middleY) * down`: `at.xy / at.z` are the metres along x and z from a
 * place in whole metres near the viewer. All that is large is taken away here, in `Double`: by floats of a shader an eye 100 km away, as that of an orthographic view is, would shake its lines.
 *
 * @param depthPer    times `at.z`, less `depthFar`, is the depth of the floor there; it is not before the eye where the first of them is not above zero
 * @param depthMiddle of the floor at the middle, where the difference of the two is nearly nothing for an eye that is far away
 * @param depthFar    `depthOfFar` of the camera
 * @param carpet      metres: thinner things lie in the floor
 * @param away        of the eye from the floor, metres
 * @param axisX       of the place, `axisZ` its z */
private[engine] final case class FloorView(middle: Pga3dVector, depthPer: Float,
                                           across: Pga3dVector, away: Float,
                                           down: Pga3dVector, middleX: Float,
                                           middleY: Float, axisX: Float, axisZ: Float, depthMiddle: Float,
                                           depthFar: Float, carpet: Float, pad: Pad[8] = Pad()) derives GpuStruct


private[engine] object FloorView {
  given CanEqual[FloorView | Null, FloorView | Null] = CanEqual.derived

  /** null for an eye that is in the floor
   *
   * @param height of the floor */
  def apply(group: ViewGroup, height: Double): FloorView | Null = {
    val camera = group.cameras(0)
    val eye = camera.eye
    val above = eye.y - height
    if (above == 0) return null

    val viewer = eye + camera.axisForward * camera.begins
    val (placeX, placeZ) = (Math.rint(viewer.x), Math.rint(viewer.z))
    val (eastward, northward) = (eye.x - placeX, eye.z - placeZ)

    /** of a ray, which meets the floor at `eye - above / ray.y * ray` */
    def onFloor(ray: Pga3dVector): Pga3dVector = Pga3dVector(eastward * ray.y - above * ray.x, northward * ray.y - above * ray.z, ray.y)

    val (corner, ahead) = (camera.towards(0, 0), camera.towards(0.5, 0.5))
    val depthPer = -camera.near / above
    FloorView(
      middle = onFloor(ahead), depthPer = depthPer.toFloat,
      across = onFloor((camera.towards(1, 0) - corner) / group.width), away = Math.abs(above).toFloat,
      down = onFloor((camera.towards(0, 1) - corner) / group.height), middleX = group.x + 0.5f * group.width,
      middleY = group.y + 0.5f * group.height, axisX = placeX.toFloat, axisZ = placeZ.toFloat, depthMiddle = (depthPer * ahead.y - camera.depthOfFar).toFloat,
      depthFar = camera.depthOfFar.toFloat, carpet = Math.clamp(carpetShare * Math.abs(viewer.y - height), leastCarpet, mostCarpet).toFloat)
  }

  // of the height of the viewer, who comes near to what is small
  private inline val carpetShare = 0.002
  private inline val leastCarpet = 1e-5
  private inline val mostCarpet = 0.01
}
