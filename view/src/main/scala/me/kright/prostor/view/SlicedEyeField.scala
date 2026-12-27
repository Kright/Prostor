package me.kright.prostor.view

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

/** A map of all displays by angles, that of an [[EyeField]], cut into slices by the distance: for what is in the air before them.
 *
 * @param texel    radians
 * @param evenly   m: up to here the slices are about even, farther they grow with the distance
 * @param farthest m: the end of the last one */
final class SlicedEyeField(field: EyeField, texel: Double, slices: Int, evenly: Double, farthest: Double) {
  /** a multiple of 16, with a border of a texel: what is read is always between two that are written */
  val width: Int = rounded(field.width / texel + 2)
  val height: Int = rounded(field.height / texel + 2)
  private val sliceRate = Math.log(1 + farthest / evenly) / slices
  /** the axes of the map as it is turned now; by numbers, for a frame allocates nothing */
  private var rightX, rightY, rightZ, upX, upY, upZ, aheadX, aheadY, aheadZ = 0.0

  /** see `EyeField.holdsFor` */
  def holdsFor(viewpoint: Viewpoint): Boolean = field.holdsFor(viewpoint)

  /** @param viewpoint this [[holdsFor]] */
  def turnTo(viewpoint: Viewpoint): Unit = {
    val right = field.rightOf(viewpoint)
    rightX = right.x
    rightY = right.y
    rightZ = right.z
    val up = field.upOf(viewpoint)
    upX = up.x
    upY = up.y
    upZ = up.z
    val ahead = field.aheadOf(viewpoint)
    aheadX = ahead.x
    aheadY = ahead.y
    aheadZ = ahead.z
  }

  /** after [[turnTo]]; inline, for an object of it would be made each frame */
  inline def seenFrom(eye: Pga3dPoint, origin: Pga3dPoint): EyeSlices = {
    EyeSlices(Pga3dVector(rightX, rightY, rightZ), texel.toFloat, Pga3dVector(upX, upY, upZ), slices, Pga3dVector(aheadX, aheadY, aheadZ), sliceRate.toFloat,
      Pga3dVector(eye.x - origin.x, eye.y - origin.y, eye.z - origin.z),
      cornerX = (field.middleX - width * texel / 2).toFloat, cornerY = (field.middleY - height * texel / 2).toFloat, width, height, evenly.toFloat)
  }

  private def rounded(texels: Double): Int = Math.ceil(texels / 16).toInt * 16
}
