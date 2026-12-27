package me.kright.prostor.vulkan.struct

import me.kright.arrayview.ArrayView2dFlat

/** `mat4`; the rows of the array become the columns GLSL stores */
final case class Mat4(matrix: ArrayView2dFlat[Double]) {
  require(matrix.shape0 == 4 && matrix.shape1 == 4, s"a matrix of ${matrix.shape0} rows and ${matrix.shape1} columns for a mat4")
}
