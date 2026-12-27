package me.kright.prostor.model

import me.kright.arrayview.{ArrayView2d, ArrayView2dFlat}
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.matrix.*
import me.kright.gametools.pga3d.geom.Pga3dMatrix4d
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}

/**
 * The transform of a node in a file, `place × rest`: a node keeps the first factor, the second is baked into its meshes and handed on to its
 * children. A reader begins with [[AffineSplit.id]] and calls `child` for each node on its way down.
 *
 * @param rest 4 × 4: mirrors, shears and ratios of scales; it moves nothing and its determinant is 1 or -1
 */
final class AffineSplit(val place: Placement, val rest: ArrayView2dFlat[Double]) {
  /**
   * The authored rotation stays: it is `rotation` itself, seen from the axes that `rest` turns or mirrors to.
   *
   * @param scale of any signs, but not 0
   */
  def child(translation: Pga3dVector, rotation: Pga3dRotor, scale: Pga3dVector): AffineSplit =
    childOf(translation, rotation.normalizedByNorm,
      stretch = Pga3dMatrix4d.fromFrame(
        origin = Pga3dPoint.center,
        ox = Pga3dVector.x * scale.x,
        oy = Pga3dVector.y * scale.y,
        oz = Pga3dVector.z * scale.z))

  /** The rotation is that of the polar decomposition; a mirror is taken to be along x, applied before it. */
  def child(affine: ArrayView2d[Double]): AffineSplit = {
    val linear = affine.copy
    for (row <- FastRange(3)) {
      linear(row, 3) = 0.0
    }
    val rotation = Pga3dRotor.nearestTo(if (linear.determinant < 0) linear * AffineSplit.mirrorX else linear)
    childOf(Pga3dVector(affine(0, 3), affine(1, 3), affine(2, 3)), rotation,
      stretch = Placement(rotation.toMotor).toMatrix.transposed * linear)
  }

  /** `rest` without its stretch: the first factor of its polar decomposition */
  private def turnAndMirrorOfRest: ArrayView2d[Double] = {
    if (rest.determinant < 0) Pga3dRotor.nearestTo(rest * AffineSplit.mirrorX).toMatrix4d * AffineSplit.mirrorX
    else Pga3dRotor.nearestTo(rest).toMatrix4d
  }

  private def childOf(translation: Pga3dVector, rotation: Pga3dRotor, stretch: ArrayView2d[Double]): AffineSplit = {
    val turn = Placement(rotation.toMotor).toMatrix
    val linear = rest * turn * stretch
    val determinant = linear.determinant
    require(determinant != 0.0 && determinant.isFinite, s"the transform of a node flattens it or is not finite: its determinant is $determinant")

    val turnOfRest = turnAndMirrorOfRest
    val childRotation = Pga3dRotor.fromMatrix(turnOfRest * turn * turnOfRest.transposed)
    val childScale = Math.cbrt(Math.abs(determinant))
    val childTranslation = Pga3dTranslator.addVector(Pga3dMatrix4d.multiplyAffine(rest, translation))
    AffineSplit(
      place = Placement(childTranslation.geometric(childRotation), childScale),
      rest = Placement(childRotation.toMotor, childScale).toMatrix.inverted * linear)
  }
}

object AffineSplit {
  val id: AffineSplit = AffineSplit(Placement.id, identityMatrix(4))

  val mirrorX: ArrayView2dFlat[Double] =
    Pga3dMatrix4d.fromFrame(Pga3dPoint.center, -Pga3dVector.x, Pga3dVector.y, Pga3dVector.z)
}
