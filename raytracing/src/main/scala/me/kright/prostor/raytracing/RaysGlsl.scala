package me.kright.prostor.raytracing

import me.kright.prostor.glsl.GlslPiece


import scala.collection.immutable.ArraySeq

object RaysGlsl {
  /** whole ones, beside those of a scene with [[RayReflections]] */
  val shaders: ArraySeq[GlslPiece] = ArraySeq(GatherPass.shader)
}
