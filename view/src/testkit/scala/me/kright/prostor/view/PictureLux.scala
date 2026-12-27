package me.kright.prostor.view

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.vulkan.VulkanDevice

import scala.collection.immutable.ArraySeq

/** what a picture gives an eye */
object PictureLux {
  /** of each display and eye */
  def of(viewpoint: Viewpoint, picture: HdrPicture, channel: Radiance => Double = _.g)(using VulkanDevice): ArraySeq[Double] = {
    val layers = ArraySeq.tabulate(picture.layers)(HdrTestPixels.of(picture, _))
    for (group <- viewpoint.groups; (camera, layer) <- group.cameras.zipWithIndex) yield {
      val pixels = for (y <- group.y until group.y + group.height; x <- group.x until group.x + group.width; nits = channel(layers(layer).nits(x, y)) if nits != 0)
        yield nits * solidAngle(group, camera, x - group.x, y - group.y)
      pixels.sum
    }
  }

  /** of a pixel, by its corners */
  def solidAngle(group: ViewGroup, camera: Camera, x: Int, y: Int): Double = {
    def corner(dx: Int, dy: Int): Pga3dVector = camera.towards((x + dx).toDouble / group.width, (y + dy).toDouble / group.height).normalizedByNorm

    val across = corner(1, 1) - corner(0, 0)
    val other = corner(0, 1) - corner(1, 0)
    0.5 * Pga3dVector.crossRightHanded(across, other).norm
  }
}
