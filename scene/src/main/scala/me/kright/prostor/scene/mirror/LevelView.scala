package me.kright.prostor.scene.mirror

import me.kright.gametools.pga3d.{Pga3dPlane, Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.ViewGroup
import me.kright.prostor.vulkan.struct.{GpuSampler, GpuStruct, GpuTexture, Pad}

/** A picture of a [[me.kright.prostor.scene.LevelMirror]], for the shader of a material; places are metres from the origin of the frame.
 *
 * @param eye    who looks, over the level
 * @param perNit 1 / the scale of the picture; 0 after the last one
 * @param toX    over `(place, 1)`: where in the image it is, 0 to 1, times `toDepth`, which is metres along the axis of the camera
 * @param leastX of the picture in the image, 0 to 1
 * @param near   over a texel of `depth` it is what `toDepth` would be
 * @param seen   cd/m² times the scale, times how much of a texel has a thing in it, which is `a` */
final case class LevelView(eye: Pga3dVector, perNit: Float,
                           toX: Pga3dPlane, toY: Pga3dPlane, toDepth: Pga3dPlane,
                           leastX: Float, leastY: Float, mostX: Float, mostY: Float,
                           near: Float, seen: GpuTexture, depth: GpuTexture, filtering: GpuSampler) derives GpuStruct


object LevelView {
  /** @param group  of the camera under the level, in an image of `width` x `height` */
  private[scene] def apply(eye: Pga3dPoint, group: ViewGroup, origin: Pga3dPoint, scale: Double, seen: GpuTexture, depth: GpuTexture, width: Int, height: Int, filtering: GpuSampler): LevelView = {
    val camera = group.cameras(0)
    val window = camera.window
    val image = camera.eye - origin
    val (forward, right, up) = (camera.axisForward, camera.axisRight, camera.axisUp)
    val (perX, perY) = (group.width / window.width / width, group.height / window.height / height)

    def plane(normal: Pga3dVector): Pga3dPlane = Pga3dPlane(normal.x, normal.y, normal.z, -normal.antiDotI(image))

    LevelView(eye = eye - origin, perNit = (1 / scale).toFloat,
      toX = plane(right * perX + forward * (group.x.toDouble / width - window.left * perX)),
      toY = plane(up * -perY + forward * (group.y.toDouble / height + window.top * perY)),
      toDepth = plane(forward),
      leastX = (group.x + 0.5f) / width, leastY = (group.y + 0.5f) / height,
      mostX = (group.x + group.width - 0.5f) / width, mostY = (group.y + group.height - 0.5f) / height,
      near = camera.near.toFloat, seen, depth, filtering)
  }
}
