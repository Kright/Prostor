package me.kright.prostor.light

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.{Environment, HdrPicture, ViewGlsl, ViewGroup, Viewpoint}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.light.lamp.FarLampsPush
import me.kright.prostor.scene.SceneDraws
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuUntypedAddress, IVec4}

import scala.collection.immutable.ArraySeq

/** Lamps too far for their lenses to be seen, each a point of light added to four pixels: candela towards the eye over the square of the
 * distance, thinned by the air, the same light on every display. Compiled with the air of `environment`. */
final class FarLamps(compiler: ShaderCompiler, environment: Environment)(using VulkanDevice) extends AutoCloseable {
  private val program = new VulkanProgram("far_lamps", ArraySeq(
    FarLamps.vertex(environment.glsl).compile(compiler, VulkanShaderStage.Vertex),
    ViewGlsl.pointLightFragment.compile(compiler, VulkanShaderStage.Fragment)))

  /** Into the picture of `draws`, after all that is opaque and before the resolve: the depth of what is drawn hides them, sample by sample. */
  def draw(list: VulkanCommandList, draws: SceneDraws, lamps: FrameLamps): Unit = {
    val seen = draws.selection
    if (lamps.count > 0) draw(list, seen.sky, seen.viewpoint.origin, draws.groups, draws.picture, lamps)
  }

  /** the same without a scene */
  def draw(list: VulkanCommandList, viewpoint: Viewpoint, picture: HdrPicture, lamps: FrameLamps): Unit = {
    if (lamps.count > 0) draw(list, environment.write(list, viewpoint), viewpoint.origin, viewpoint.groups, picture, lamps)
  }

  private def draw(list: VulkanCommandList, sky: GpuUntypedAddress, origin: Pga3dPoint, groups: ArraySeq[ViewGroup], picture: HdrPicture, lamps: FrameLamps): Unit = {
    list.scope("far_lamps") {
      var i = 0
      while (i < groups.length) {
        val group = groups(i)
        val views = group.write(list, origin, picture)
        list.render(picture.kept, group.x, group.y, group.width, group.height) { render =>
          render.bind(program.pipeline(FarLamps.state, picture.kept))
          render.push(FarLampsPush(IVec4(group.x, group.y, group.width, group.height), views, lamps.written, sky))
          render.draw(vertices = 6 * lamps.count)
        }
        i += 1
      }
    }
  }

  override def close(): Unit = program.close()
}


object FarLamps {
  private val push = new GlslPiece("far_lamps_push", ArraySeq(GpuStruct[FarLampsPush]), "// gives: FarLampsPush push\nlayout(push_constant) uniform Push { FarLampsPush push; };")

  /** @param environment the functions of an `Environment` */
  private[light] def vertex(environment: GlslPiece): GlslPiece = {
    LightGlsl.shader("far_lamps.vert", push, LightGlsl.candela, LightGlsl.lampLens, ViewGlsl.views, ViewGlsl.places, ViewGlsl.points, ViewGlsl.light, environment)
  }

  private val state = VulkanPipelineState(cull = VulkanCull.None, depthWrite = false, blend = VulkanBlend.Add)
}
