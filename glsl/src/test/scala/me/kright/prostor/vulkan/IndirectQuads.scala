package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq

/** A grid of 100 quads, each of a colour of its own, of which compute chooses every `step`th. */
final class IndirectQuads(glsl: ShadercCompiler)(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val total = 100
  val picture: VulkanImageView = scope(new VulkanImage(VulkanImageInfo("quads/picture", VulkanFormat.Rgba8, 64, 64, target = true))).whole
  val pass = new VulkanRenderPass("quads", ArraySeq(VulkanAttachment(picture, VulkanLoad.Clear(0f, 0f, 0f, 1f))))
  val draws: VulkanBuffer[DrawIndexed] = scope(new VulkanBuffer[DrawIndexed]("quads/draws", total))
  val count: VulkanBuffer[Int] = scope(new VulkanBuffer[Int]("quads/count", 1))
  /** the first three are not of a quad */
  private val indices = scope(new VulkanIndexBuffer("quads/indices", VulkanIndexType.UInt16, 9))
  val ofQuad: VulkanIndexSlice = indices.slice(3, 6)
  device.uploads.write(indices.all)(ArraySeq(0, 0, 0, 0, 1, 2, 2, 1, 3))

  private val chooser = scope(new VulkanProgram("quads/choose", ArraySeq(glsl.compile(VulkanShaderStage.Compute,
    s"""#version 460
       |${GpuStruct[ChoosePush].glsl}
       |layout(local_size_x = 64) in;
       |layout(push_constant) uniform Push { ChoosePush push; };
       |void main() {
       |  int i = int(gl_GlobalInvocationID.x);
       |  if (i < push.total && i % push.step == 0) push.draws.at[atomicAdd(push.count.at[0], 1)] = DrawIndexed(6, 1, 0, 0, i);
       |}""".stripMargin, "choose.comp"))))

  private val drawer = scope(new VulkanProgram("quads/draw", ArraySeq(
    glsl.compile(VulkanShaderStage.Vertex,
      s"""#version 460
         |${GpuStruct[GridPush].glsl}
         |layout(push_constant) uniform Push { GridPush push; };
         |layout(location = 0) flat out vec4 color;
         |void main() {
         |  int i = gl_InstanceIndex;
         |  color = vec4(i % 7 + 1, i % 11, i % 5, 12) / 12.0;
         |  gl_Position = vec4((vec2(i % push.side, i / push.side) + 0.8 * vec2(gl_VertexIndex & 1, gl_VertexIndex >> 1)) * 2.0 / push.side - 1.0, 0.5, 1.0);
         |}""".stripMargin, "grid.vert"),
    glsl.compile(VulkanShaderStage.Fragment,
      """#version 460
        |layout(location = 0) flat in vec4 color;
        |layout(location = 0) out vec4 result;
        |void main() { result = color; }""".stripMargin, "grid.frag"))))
  private val pipeline = drawer.pipeline(VulkanPipelineState(), pass)

  def choose(list: VulkanCommandList, step: Int): Unit = {
    list.writes(draws).writes(count).compute("choose") { compute =>
      compute.bind(chooser)
      compute.push(ChoosePush(draws.output, count.output, total, step))
      compute.dispatch(2, 1, 1)
    }
  }

  inline def render(list: VulkanCommandList)(inline body: VulkanRenderCommands => Unit): Unit = {
    list.render(pass) { render =>
      bind(render)
      render.indices(ofQuad)
      body(render)
    }
  }

  def bind(render: VulkanRenderCommands): Unit = {
    render.bind(pipeline)
    render.push(GridPush(side = 10))
  }

  def frame(list: VulkanCommandList, step: Int): Unit = {
    list.clearDraws(draws.all, count.all)
    choose(list, step)
    list.reads(draws).reads(count)
    render(list)(_.drawIndirect(draws.all, count.all))
  }

  /** the picture of these quads, each drawn by a call of its own */
  def direct(chosen: Seq[Int]): VulkanTestPixels = {
    device.queue.run("quads/direct")(render(_)(render => chosen.foreach(i => render.drawIndexed(6, firstInstance = i))))
    VulkanTestPixels.of(picture)
  }

  override def close(): Unit = scope.close()
}


final case class ChoosePush(draws: GpuOutput[DrawIndexed], count: GpuOutput[Int], total: Int, step: Int) derives GpuStruct

final case class GridPush(side: Int) derives GpuStruct
