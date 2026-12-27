package me.kright.prostor.light

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuStruct, Pad}

import scala.collection.immutable.ArraySeq

final case class FlatDepthPush(depth: Float, slopeX: Float, slopeY: Float, pad: Pad[4] = Pad()) derives GpuStruct

/** Draws a plane over the rectangle of a pass and far beyond it: `depth` in the middle, and how much it changes from there to the right and to the top. */
final class FlatDepth(glsl: ShaderCompiler)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val program = scope(new VulkanProgram("test/flat", ArraySeq(glsl.compile(VulkanShaderStage.Vertex,
    s"""#version 460
       |${GpuStruct[FlatDepthPush].glsl}
       |layout(push_constant) uniform Push { FlatDepthPush push; };
       |void main() {
       |  vec2 at = vec2(gl_VertexIndex == 1 ? 3.0 : -1.0, gl_VertexIndex == 2 ? 3.0 : -1.0);
       |  gl_Position = vec4(at, push.depth + dot(at, vec2(push.slopeX, push.slopeY)), 1.0);
       |}
       |""".stripMargin, "flat.vert"))))
  private val state = VulkanPipelineState(depthClamp = true)

  /** into a pass that is open */
  def draw(render: VulkanRenderCommands, pass: VulkanRenderPass, depth: Float, slopeX: Float = 0, slopeY: Float = 0): Unit = {
    render.bind(program.pipeline(state, pass))
    render.push(FlatDepthPush(depth, slopeX, slopeY))
    render.draw(vertices = 3)
  }

  override def close(): Unit = scope.close()
}


object FlatDepth {
  /** what D16 keeps of a depth */
  inline val steps = 65535
}
