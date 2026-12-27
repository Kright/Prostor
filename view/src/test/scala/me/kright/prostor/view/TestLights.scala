package me.kright.prostor.view

import me.kright.prostor.glsl.{CoveringProgram, GlslPiece}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq

final case class TestLightsPush(lights: GpuAddress[Shown], width: Int, pad: Pad[4]) derives GpuStruct

/** Gives each pixel of a picture a light of its own, row by row, as any shader of a program would. */
final class TestLights(compiler: ShaderCompiler)(using device: VulkanDevice) extends AutoCloseable {
  val program: CoveringProgram = new CoveringProgram("lights", TestLights.fragment, compiler)

  /** and resolves it */
  def draw(list: VulkanCommandList, picture: HdrPicture, lights: Int => Radiance): Unit = {
    val written = list.write(picture.width * picture.height)(i => Shown(lights(i), picture.scale.toFloat))
    list.render(picture.cleared)(render => program.draw(render)(TestLightsPush(written, picture.width, Pad())))
    picture.resolve(list)
  }

  /** what is in the picture after it */
  def drawn(picture: HdrPicture, lights: Int => Radiance): HdrTestPixels = {
    device.queue.run("test/lights")(draw(_, picture, lights))
    HdrTestPixels.of(picture)
  }

  override def close(): Unit = program.close()
}


object TestLights {
  private val push = new GlslPiece("lights_push", ArraySeq(GpuStruct[TestLightsPush]), "layout(push_constant) uniform Push { TestLightsPush push; };", ViewGlsl.light)

  private val fragment = new GlslPiece("lights.frag", ArraySeq.empty,
    """layout(location = 0) out vec4 color;
      |void main() {
      |  Shown light = push.lights.at[int(gl_FragCoord.y) * push.width + int(gl_FragCoord.x)];
      |  color = vec4(toFrame(light.nits, light.scale), 1.0);
      |}
      |""".stripMargin, push)
}
