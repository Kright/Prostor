package me.kright.prostor.glsl

import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** A fragment shader for every pixel of a pass: one triangle covers all of it, infinitely far, so by the default `state` it is behind what stands there. */
final class CoveringProgram(label: String, fragment: GlslPiece, compiler: ShaderCompiler, val state: VulkanPipelineState = VulkanPipelineState())(using VulkanDevice) extends AutoCloseable {
  val raw: VulkanProgram = new VulkanProgram(label, ArraySeq(
    CoveringProgram.vertex.compile(compiler, VulkanShaderStage.Vertex),
    fragment.compile(compiler, VulkanShaderStage.Fragment)))

  /** makes its pipeline on any thread, before the first frame that draws into `targets` */
  def prepare(targets: VulkanTargetFormats): Unit = raw.pipeline(state, targets)

  inline def draw[T](render: VulkanRenderCommands)(inline push: T)(using GpuStruct[T]): Unit = {
    render.bind(raw.pipeline(state, render.targets))
    render.push(push)
    render.draw(vertices = 3)
  }

  override def close(): Unit = raw.close()
}


object CoveringProgram {
  val vertex: GlslPiece = new GlslPiece("covering.vert", ArraySeq.empty,
    "// gives: void main()\nvoid main() { gl_Position = vec4(gl_VertexIndex == 1 ? 3.0 : -1.0, gl_VertexIndex == 2 ? 3.0 : -1.0, 0.0, 1.0); }")
}
