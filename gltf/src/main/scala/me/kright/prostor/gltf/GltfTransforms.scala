package me.kright.prostor.gltf

import me.kright.arrayview.{ArrayView2d, ArrayView2dFlat}
import me.kright.gametools.matrix.Matrix4d
import me.kright.gametools.pga3d.geom.Pga3dMatrix4d
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dVector}

/** Between the numbers of glTF and the types of pga3d. */
object GltfTransforms {
  /** a quaternion of any length but zero */
  def rotor(x: Double, y: Double, z: Double, w: Double, place: GltfPlace): Pga3dRotor = {
    val length = Math.sqrt(x * x + y * y + z * z + w * w)
    if (!(length > 0 && length.isFinite)) place.refuse(s"the rotation ($x, $y, $z, $w) is no quaternion of a rotation")
    Pga3dRotor(s = w / length, xy = -z / length, xz = y / length, yz = -x / length)
  }

  def matrix(translation: Pga3dVector, rotation: Pga3dRotor, scale: Pga3dVector): ArrayView2dFlat[Double] =
    Pga3dMatrix4d.fromFrame(
      origin = Pga3dPoint.center + translation,
      ox = rotation.axisX * scale.x,
      oy = rotation.axisY * scale.y,
      oz = rotation.axisZ * scale.z)

  /** @param columns 16 numbers, column after column */
  def matrix(columns: IndexedSeq[Double], place: GltfPlace): ArrayView2d[Double] = {
    val result = Matrix4d(columns.toArray).transposed
    if (result(3, 0) != 0 || result(3, 1) != 0 || result(3, 2) != 0 || result(3, 3) != 1) {
      place.refuse(s"the last row of its matrix is ${(0 until 4).map(result(3, _)).mkString(" ")}, not 0 0 0 1")
    }
    result
  }

  def isFlat(scale: Pga3dVector): Boolean =
    scale.x == 0 || scale.y == 0 || scale.z == 0
}
