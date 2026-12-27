package me.kright.prostor.scene

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** An element of a `PositionStream`. */
final case class VertexPosition(x: Float, y: Float, z: Float) derives GpuStruct, CanEqual


object VertexPosition {
  val glsl: GlslPiece = new GlslPiece("vertex_position", ArraySeq(GpuStruct[VertexPosition]),
    "// gives: vec3 positionOf(VertexPosition vertex)\nvec3 positionOf(VertexPosition vertex) { return vec3(vertex.x, vertex.y, vertex.z); }\n")
}
