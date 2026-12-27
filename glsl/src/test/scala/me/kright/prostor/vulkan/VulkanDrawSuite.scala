package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** What tests of passes draw with: triangles whose corners are pulled by address, with colours of their own. */
trait VulkanDrawSuite extends VulkanGlslSuite {
  protected val opaque: VulkanPipelineState = VulkanPipelineState()
  protected val red: Seq[Float] = Seq(1f, 0f, 0f, 1f)
  protected val green: Seq[Float] = Seq(0f, 1f, 0f, 1f)
  protected val blue: Seq[Float] = Seq(0f, 0f, 1f, 1f)
  protected val black: VulkanLoad = VulkanLoad.Clear(0f, 0f, 0f, 1f)
  protected val far: VulkanLoad = VulkanLoad.ClearDepth(0f)

  /** @param place  an expression of `corner`, for `gl_Position`
   * @param color  GLSL of the fragment shader after `vec4 color` is known; null for no fragment shader
   * @param header declarations of the fragment shader */
  protected def cornersProgram[Push](place: String = "vec4(corner.x, corner.y, corner.z, corner.w)",
                                     color: String | Null = "result = color;",
                                     header: String = "layout(location = 0) out vec4 result;")
                                    (using push: GpuStruct[Push])(using VulkanDevice): VulkanProgram = {
    val common =
      s"""#version 460
         |#extension GL_EXT_multiview : require
         |${push.glsl}
         |${VulkanTable.glsl}
         |layout(push_constant) uniform Push { ${push.kind.glsl} push; };""".stripMargin
    val vertex =
      s"""$common
         |invariant gl_Position;
         |layout(location = 0) out vec4 color;
         |void main() {
         |  DrawCorner corner = push.corners.at[gl_VertexIndex];
         |  color = vec4(corner.red, corner.green, corner.blue, corner.alpha);
         |  gl_Position = $place;
         |}""".stripMargin
    val fragment =
      s"""$common
         |layout(location = 0) in vec4 color;
         |$header
         |void main() { $color }""".stripMargin
    val ofVertices = ArraySeq(glsl.compile(VulkanShaderStage.Vertex, vertex, "corners.vert"))
    new VulkanProgram("test/corners",
      if (color == null) ofVertices else ofVertices :+ glsl.compile(VulkanShaderStage.Fragment, fragment, "corners.frag"))
  }

  protected def target(scope: CloseableScope, label: String, format: VulkanFormat = VulkanFormat.Rgba8, size: Int = 16, layers: Int = 0,
                       samples: Int = 1, mips: Int = 1)(using VulkanDevice): VulkanImage = {
    scope(new VulkanImage(VulkanImageInfo(label, format, size, size, mips, layers, samples, target = true)))
  }

  protected def passInto(label: String, color: VulkanImageView, load: VulkanLoad = black, depth: VulkanAttachment | Null = null): VulkanRenderPass =
    new VulkanRenderPass(label, ArraySeq(VulkanAttachment(color, load)), depth)

  /** two triangles counter-clockwise over a rectangle */
  protected def quad(left: Float, bottom: Float, right: Float, top: Float, color: Seq[Float], z: Float = 0.5f, w: Float = 1f): Seq[DrawCorner] = {
    for ((x, y) <- Seq((left, bottom), (right, bottom), (left, top), (left, top), (right, bottom), (right, top)))
      yield DrawCorner(x, y, z, w, color(0), color(1), color(2), color(3))
  }

  protected def everywhere(color: Seq[Float], z: Float = 0.5f): Seq[DrawCorner] = quad(-1f, -1f, 1f, 1f, color, z)

  protected def draw(list: VulkanCommandList, render: VulkanRenderCommands, pipeline: VulkanPipeline)(corners: Seq[DrawCorner]): Unit = {
    render.bind(pipeline)
    render.push(CornersPush(list.write(corners.size)(i => corners(i))))
    render.draw(vertices = corners.size)
  }

  protected def bytes(color: Seq[Float]): Seq[Int] = color.map(channel => Math.round(channel * 255))
}
