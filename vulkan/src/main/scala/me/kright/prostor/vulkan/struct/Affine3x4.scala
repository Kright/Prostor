package me.kright.prostor.vulkan.struct

/** Three rows of an affine matrix in 48 bytes: `mat3x4` in GLSL, applied from the right, `vec4(point, 1.0) * affine`. */
final case class Affine3x4(m00: Double, m01: Double, m02: Double, m03: Double,
                           m10: Double, m11: Double, m12: Double, m13: Double,
                           m20: Double, m21: Double, m22: Double, m23: Double) derives CanEqual
