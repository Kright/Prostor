package me.kright.prostor.model

import me.kright.gametools.pga3d.Pga3dVector

/**
 * A direction in 32 bits: the octahedron |x| + |y| + |z| = 1 is unfolded into the square [-1, 1]², +z in its centre, -z in its corners.
 *
 * A normal is 2 × snorm16, `unpackSnorm2x16` of GLSL. A tangent is snorm16, snorm15 and, in the highest bit, the sign of the bitangent.
 * The length of a packed vector does not matter; one of no length becomes +z.
 */
object OctahedralNormal {
  private inline val steps16 = 32767.0
  private inline val steps15 = 16383.0

  def pack(x: Double, y: Double, z: Double): Int =
    (quantized(unfolded(x, y, z), steps16) & 0xFFFF) | (quantized(unfolded(y, x, z), steps16) << 16)

  def packTangent(x: Double, y: Double, z: Double, bitangentSign: Double): Int = {
    val signBit = if (bitangentSign < 0) 1 << 31 else 0
    (quantized(unfolded(x, y, z), steps16) & 0xFFFF) | ((quantized(unfolded(y, x, z), steps15) & 0x7FFF) << 16) | signBit
  }

  def unpack(normal: Int): Pga3dVector =
    folded(normal.toShort / steps16, (normal >> 16) / steps16)

  def unpackTangent(tangent: Int): Pga3dVector =
    folded(tangent.toShort / steps16, ((tangent << 1) >> 17) / steps15)

  def unpackSign(tangent: Int): Double =
    if (tangent < 0) -1.0 else 1.0

  /** the coordinate of the square that belongs to `along`, which is x or y; `across` is the other one */
  private def unfolded(along: Double, across: Double, z: Double): Double = {
    val scale = 1.0 / (Math.abs(along) + Math.abs(across) + Math.abs(z))
    if (z < 0) Math.copySign(1.0 - Math.abs(across) * scale, along) else along * scale
  }

  private def folded(u: Double, v: Double): Pga3dVector = {
    val z = 1.0 - Math.abs(u) - Math.abs(v)
    val behind = Math.max(-z, 0.0)
    Pga3dVector(u - Math.copySign(behind, u), v - Math.copySign(behind, v), z).normalizedByNorm
  }

  private def quantized(value: Double, steps: Double): Int =
    Math.round(value * steps).toInt
}
