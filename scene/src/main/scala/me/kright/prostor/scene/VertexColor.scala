package me.kright.prostor.scene

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.{GpuStruct, UInt}

import scala.collection.immutable.ArraySeq

/** An element of a `ColorStream`. */
final case class VertexColor(rgba: UInt) derives GpuStruct, CanEqual


object VertexColor {
  val glsl: GlslPiece = new GlslPiece("vertex_color", ArraySeq(GpuStruct[VertexColor]),
    "// gives: vec4 colorOf(VertexColor vertex)\nvec4 colorOf(VertexColor vertex) { return unpackUnorm4x8(vertex.rgba); }\n")
}
