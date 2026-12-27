package me.kright.prostor.scene

import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.{GpuStruct, UInt}

import scala.collection.immutable.ArraySeq

/** An element of a `SurfaceStream`. */
final case class VertexSurface(normal: UInt, tangent: UInt, u: Float, v: Float) derives GpuStruct, CanEqual


object VertexSurface {
  val glsl: GlslPiece = new GlslPiece("vertex_surface", ArraySeq(GpuStruct[VertexSurface]),
    """// gives: vec2 uvOf(VertexSurface vertex); vec3 normalOf(VertexSurface vertex); vec4 tangentOf(VertexSurface vertex)
      |// takes: octahedral
      |vec3 normalOf(VertexSurface vertex) { return unpackedNormal(vertex.normal); }
      |// w is the sign of the bitangent
      |vec4 tangentOf(VertexSurface vertex) { return unpackedTangent(vertex.tangent); }
      |vec2 uvOf(VertexSurface vertex) { return vec2(vertex.u, vertex.v); }
      |""".stripMargin, ViewGlsl.octahedral)
}
