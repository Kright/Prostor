package me.kright.prostor.engine

import me.kright.prostor.view.{HdrPicture, ViewGlsl, Viewpoint}
import me.kright.prostor.glsl.{CoveringProgram, GlslPiece}
import me.kright.prostor.tone.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq

final case class GreenTonePush(onto: GpuAddress[ScreenData], glare: GpuAddress[GlareData], picture: GpuTextureArray, x: Int, y: Int, pad: Pad[4] = Pad()) derives GpuStruct

/** what a program could write from the parts of prostor-tone: the green alone, with the halo of the eye */
final class GreenTone(compiler: ShaderCompiler, hasGlare: Boolean)(using VulkanDevice) extends Tone {
  private val glare = Option.when(hasGlare)(new Glare(compiler))
  private val reader = new GlareReader(glare.orNull)
  private val passes = new ShownPasses
  private val program = new CoveringProgram("green", GreenTone.fragment, compiler)

  override def prepare(list: VulkanCommandList, viewpoint: Viewpoint, picture: HdrPicture, screens: ArraySeq[Screen]): Unit =
    for (it <- glare) it.draw(list, viewpoint, picture, screens)

  override def drawPart(list: VulkanCommandList, picture: HdrPicture, shown: VulkanImage, x: Int, y: Int, screen: Screen): Unit = {
    val pass = passes.into(picture, shown, x, y, screen.signal)
    val onto = list.write(screen.data)
    list.render(pass) { render =>
      program.draw(render)(GreenTonePush(onto, reader.write(list, picture), picture.resolved.whole.textureArray, x, y))
    }
  }

  override def close(): Unit = {
    program.close()
    glare.foreach(_.close())
  }
}


object GreenTone {
  private val fragment = new GlslPiece("green.frag", ArraySeq(GpuStruct[GreenTonePush]),
    """#extension GL_EXT_multiview : require
      |#extension GL_EXT_samplerless_texture_functions : require
      |layout(push_constant) uniform Push { GreenTonePush push; };
      |layout(location = 0) out vec4 shown;
      |void main() {
      |  vec2 pixel = gl_FragCoord.xy + vec2(push.x, push.y);
      |  vec3 stored = texelFetch(arrays[push.picture], ivec3(pixel, gl_ViewIndex), 0).rgb;
      |  vec4 halo;
      |  stored = withGlare(push.glare.at[0], stored, pixel, gl_ViewIndex, halo) + halo.rgb;
      |  ScreenData onto = push.onto.at[0];
      |  shown = vec4(onScreen(onto, vec3(0.0, min(stored.g / white, onto.headroom), 0.0)), 1.0);
      |}
      |""".stripMargin, ViewGlsl.table, ToneGlsl.light, ToneGlsl.glareSeen, ToneGlsl.screen)
}
