package me.kright.prostor.model

import me.kright.arrayview.{ArrayView2d, ArrayView2dFlat}
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.matrix.*
import me.kright.gametools.pga3d.geom.Pga3dMatrix4d

import java.lang.foreign.Arena

/** Applies one affine map to meshes; a mirror also turns the winding and the sign of the tangents over. */
final class MeshTransformer(val affine: ArrayView2d[Double]) {
  val determinant: Double = affine.determinant
  require(determinant != 0.0 && determinant.isFinite, s"meshes cannot be transformed by a matrix with determinant $determinant")

  val isMirror: Boolean = determinant < 0

  /** errors of lods grow by no more than this */
  val largestStretch: Double = {
    val linear = affine.view(0 until 3, 0 until 3)
    val squares = SymmetricMatrixDiagonalization.eigen(linear.transposed * linear).diagonal
    Math.sqrt(Math.max(squares(0), Math.max(squares(1), squares(2))))
  }

  private val ofNormals: ArrayView2dFlat[Double] = affine.inverted.transposed.copy

  def transform(mesh: Mesh)(using Arena): Mesh = {
    require(mesh.bones == null, s"$mesh has bones, which take it from where it lies: transform it before it gets them")
    require(mesh.missing == null, s"$mesh has its coarse versions alone, and what it knows of the finer ones would be of the mesh as it was: transform the whole one")
    new Mesh(mesh.name,
      positions = transform(mesh.positions),
      surface = transform(mesh.surface, mesh.hasTangents),
      hasTangents = mesh.hasTangents,
      colors = if (mesh.colors != null) ColorStream(StreamMemory.copy(mesh.colors.memory)) else null,
      indices = transform(mesh.indices),
      lods = mesh.lods.map(lod => lod.copy(error = lod.error * largestStretch)))
  }

  private def transform(positions: PositionStream)(using Arena): PositionStream = {
    val result = PositionStream.allocate(positions.size)
    for (i <- FastRange(positions.size)) {
      result(i) = Pga3dMatrix4d.multiplyAffine(affine, positions(i))
    }
    result
  }

  private def transform(surface: SurfaceStream, hasTangents: Boolean)(using Arena): SurfaceStream = {
    val signChange = if (isMirror) -1.0 else 1.0
    val result = SurfaceStream(StreamMemory.copy(surface.memory))
    for (i <- FastRange(surface.size)) {
      result.setNormal(i, Pga3dMatrix4d.multiplyAffine(ofNormals, surface.normal(i)))
      if (hasTangents) {
        result.setTangent(i, Pga3dMatrix4d.multiplyAffine(affine, surface.tangent(i)), signChange * surface.bitangentSign(i))
      }
    }
    result
  }

  private def transform(indices: IndexStream)(using Arena): IndexStream = {
    val result = IndexStream(StreamMemory.copy(indices.memory), indices.wide)
    if (isMirror) {
      for (triangle <- FastRange(indices.size / 3)) {
        result(3 * triangle + 1) = indices(3 * triangle + 2)
        result(3 * triangle + 2) = indices(3 * triangle + 1)
      }
    }
    result
  }
}
