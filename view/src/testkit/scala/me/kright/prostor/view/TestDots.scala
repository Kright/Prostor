package me.kright.prostor.view

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.GpuPlaces.*
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq

/** a triangle around a place, all of it at the depth of the place
 *
 * @param radius of the circle around it, in pixels */
final case class Dot(metres: IVec3, radius: Float, inside: Pga3dVector, pad: Pad[4], nits: Radiance, pad1: Pad[4]) derives GpuStruct


object Dot {
  def apply(place: Pga3dPoint, radius: Double, nits: Radiance): Dot = Dot(place.wholeMetres, radius.toFloat, place.insideMetre, Pad(), nits, Pad())

  def gray(nits: Double): Radiance = Radiance(nits, nits, nits)
}


final case class TestDotsPush(views: GpuAddress[GpuView], dots: GpuAddress[Dot], pixelX: Float, pixelY: Float) derives GpuStruct

/** draws dots with the pieces a program of one's own would use */
final class TestDots(compiler: ShaderCompiler)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val vertex = TestDots.vertex.compile(compiler, VulkanShaderStage.Vertex)
  val colored: VulkanProgram = scope(new VulkanProgram("dots/colored", ArraySeq(vertex, TestDots.fragment.compile(compiler, VulkanShaderStage.Fragment))))
  val depthOnly: VulkanProgram = scope(new VulkanProgram("dots/depth_only", ArraySeq(vertex)))

  /** into each group of the viewpoint */
  def draw(list: VulkanCommandList, picture: HdrPicture, pass: VulkanRenderPass, viewpoint: Viewpoint, dots: ArraySeq[Dot],
           state: VulkanPipelineState = VulkanPipelineState()): Unit = {
    val written = list.write(dots.size)(i => dots(i))
    val program = if (pass.colors.isEmpty) depthOnly else colored
    for (group <- viewpoint.groups) {
      val views = group.write(list, viewpoint.origin, picture)
      list.render(pass, group.x, group.y, group.width, group.height) { render =>
        render.bind(program.pipeline(state, pass))
        render.push(TestDotsPush(views, written, pixelX = 2f / group.width, pixelY = 2f / group.height))
        render.draw(vertices = 3 * dots.size)
      }
    }
  }

  override def close(): Unit = scope.close()
}


object TestDots {
  private val common = new GlslPiece("dots", ArraySeq(GpuStruct[TestDotsPush]),
    "layout(push_constant) uniform Push { TestDotsPush push; };", ViewGlsl.views, ViewGlsl.places, ViewGlsl.light)

  private val vertex = new GlslPiece("dots.vert", ArraySeq.empty,
    """const vec2 corners[3] = vec2[](vec2(-0.866, -0.5), vec2(0.866, -0.5), vec2(0.0, 1.0));
      |layout(location = 0) flat out vec3 nits;
      |invariant gl_Position;
      |void main() {
      |  GpuView view = push.views.at[gl_ViewIndex];
      |  Dot point = push.dots.at[gl_VertexIndex / 3];
      |  gl_Position = view.clip * vec4(nearOrigin(point.metres, point.inside, view.origin), 1.0);
      |  gl_Position.xy += corners[gl_VertexIndex % 3] * point.radius * vec2(push.pixelX, push.pixelY) * gl_Position.w;
      |  nits = point.nits;
      |}
      |""".stripMargin, common)

  private val fragment = new GlslPiece("dots.frag", ArraySeq.empty,
    """layout(location = 0) flat in vec3 nits;
      |layout(location = 0) out vec4 color;
      |void main() { color = vec4(toFrame(nits, push.views.at[gl_ViewIndex].scale), 1.0); }
      |""".stripMargin, common)
}
