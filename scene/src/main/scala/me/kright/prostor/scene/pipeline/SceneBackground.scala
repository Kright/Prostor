package me.kright.prostor.scene.pipeline

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{GpuView, ViewGlsl}
import me.kright.prostor.glsl.{CoveringProgram, GlslPiece}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuUntypedAddress}

import scala.collection.immutable.ArraySeq

/** The environment where nothing stands: a triangle infinitely far away. */
private[scene] final class SceneBackground(compiler: ShaderCompiler, environment: GlslPiece)(using VulkanDevice) extends AutoCloseable {
  private val program = new CoveringProgram("scene/background", SceneBackground.fragment(environment), compiler, VulkanPipelineState(depthWrite = false))

  /** on any thread, before the first frame that draws into `formats` */
  def prepare(formats: VulkanTargetFormats): Unit = program.prepare(formats)

  def draw(render: VulkanRenderCommands, views: GpuAddress[GpuView], sky: GpuUntypedAddress): Unit = program.draw(render)(SkyPush(views, sky))

  override def close(): Unit = program.close()
}


private[scene] object SceneBackground {
  private val push: GlslPiece = new GlslPiece("background_push", ArraySeq(GpuStruct[SkyPush]), "// gives: SkyPush push\nlayout(push_constant) uniform Push { SkyPush push; };", ViewGlsl.views)

  def fragment(environment: GlslPiece): GlslPiece = new GlslPiece("background.frag", ArraySeq.empty,
    """// gives: void main()
      |// takes: background_push, environment, light, views
      |layout(location = 0) out vec4 color;
      |void main() {
      |  GpuView view = push.views.at[gl_ViewIndex];
      |  vec3 ray = rayAt(view, gl_FragCoord.xy);
      |  color = vec4(toFrame(skyBehind(push.sky, view.eye + view.begins * ray, normalize(ray)), view.scale), 1.0);
      |}
      |""".stripMargin, push, ViewGlsl.light, environment)
}
