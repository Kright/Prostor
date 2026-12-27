package me.kright.prostor.glsl

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** a `vec4` out of a shader */
final case class Answer(x: Float, y: Float, z: Float, w: Float) derives GpuStruct {
  def xyz: Pga3dVector = Pga3dVector(x, y, z)
}


object Answer {
  val glsl: GlslPiece = new GlslPiece("answer", ArraySeq(GpuStruct[Answer]), "Answer answerOf(vec4 v) { return Answer(v.x, v.y, v.z, v.w); }")
}
