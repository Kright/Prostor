package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.*

import java.lang.foreign.{MemorySegment, ValueLayout}
import scala.collection.immutable.ArraySeq

/** The examples of `vulkan/README.md`, and the first triangle. */
class VulkanReadmeSuite extends VulkanDeviceSuite {
  private val ringsText =
    s"""#version 460
       |${GpuStruct[RingsPush].glsl}
       |${VulkanTable.glsl}
       |layout(local_size_x = 8, local_size_y = 8) in;
       |layout(push_constant) uniform Push { RingsPush push; };
       |void main() {
       |  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
       |  float wave = sin(distance(texel + 0.5, vec2(push.size) / 2.0) / push.width);
       |  imageStore(storages[push.to], texel, vec4(0.5 + 0.5 * wave, 0.5, 1.0, 1.0));
       |}""".stripMargin
  private val cardsHead =
    s"""#version 460
       |${GpuStruct[CardsPush].glsl}
       |${VulkanTable.glsl}
       |layout(push_constant) uniform Push { CardsPush push; };""".stripMargin
  private val cardsVertex =
    s"""$cardsHead
       |layout(location = 0) out vec2 uv;
       |void main() {
       |  int corner = int[](0, 2, 1, 1, 2, 3)[gl_VertexIndex];
       |  uv = vec2(corner & 1, corner >> 1);
       |  Card card = push.cards.at[gl_InstanceIndex];
       |  gl_Position = vec4(card.x + uv.x * card.size, card.y - uv.y * card.size, 0.5, 1.0);
       |}""".stripMargin
  private val cardsFragment =
    s"""$cardsHead
       |layout(location = 0) in vec2 uv;
       |layout(location = 0) out vec4 result;
       |void main() { result = texture(sampler2D(textures[push.picture], samplers[push.linear]), uv); }""".stripMargin

  test("a program of its own: a pass of compute writes a picture, a pass of draws shows it on four cards") {
    vulkan match {
      case why: String => cancel(why)
      case instance: VulkanInstance if instance.devices.isEmpty => cancel("no device of Vulkan on this machine")
      case _: VulkanInstance => drawCards()
    }
  }

  private def drawCards(): Unit = {
    val scope = new CloseableScope
    try {
      val instance = scope(new VulkanInstance("cards", VulkanValidation.Core))
      given device: VulkanDevice = scope(new VulkanDevice(instance))
      val glsl = scope(new ShadercCompiler)

      val rings = scope(new VulkanImage(VulkanImageInfo("cards/rings", VulkanFormat.Rgba8, 64, 64, storage = true)))
      val picture = scope(new VulkanImage(VulkanImageInfo("cards/picture", VulkanFormat.Rgba8, 160, 160, target = true)))
      val cards = scope(new VulkanBuffer[Card]("cards/places", 4))
      device.uploads.write(cards.all)(i => Card(x = i % 2 - 0.9f, y = i / 2 - 0.1f, size = 0.8f))
      val linear = device.samplers(VulkanSamplerInfo(VulkanFilter.Linear))

      val ringsProgram = scope(new VulkanProgram("cards/rings", ArraySeq(glsl.compile(VulkanShaderStage.Compute, ringsText, "rings.comp"))))
      val cardsProgram = scope(new VulkanProgram("cards/program", ArraySeq(
        glsl.compile(VulkanShaderStage.Vertex, cardsVertex, "cards.vert"),
        glsl.compile(VulkanShaderStage.Fragment, cardsFragment, "cards.frag"))))
      val pass = new VulkanRenderPass("cards", ArraySeq(VulkanAttachment(picture.whole, VulkanLoad.Clear(0f, 0f, 0f, 1f))))
      val pipeline = cardsProgram.pipeline(VulkanPipelineState(), pass)
      val pixels = scope(new VulkanReadback("cards/pixels", picture.whole.bytes))

      device.queue.run("cards") { list =>
        list.writes(rings.whole).compute("rings") { compute =>
          compute.bind(ringsProgram)
          compute.push(RingsPush(rings.whole.storage, size = 64, width = 2f))
          compute.dispatch(8, 8, 1)
        }
        list.render(pass) { render =>
          render.bind(pipeline)
          render.push(CardsPush(cards.address, rings.whole.texture, linear))
          render.draw(vertices = 6, instances = 4)
        }
        list.read(picture.whole, pixels)
      }
      val rgba: MemorySegment = pixels.await()

      val seen = new VulkanTestPixels(160, 160, rgba.toArray(ValueLayout.JAVA_BYTE)).save("cards")
      for ((x, y) <- seen.all) {
        val (inX, inY) = (x % 80 - 8, y % 80 - 8)
        if (inX < 0 || inX >= 64 || inY < 0 || inY >= 64) assert(seen.rgba(x, y) == Seq(0, 0, 0, 255), s"at $x, $y")
        else {
          val red = 127.5 + 127.5 * Math.sin(Math.hypot(inX + 0.5 - 32, inY + 0.5 - 32) / 2)
          assert(isNear(seen.rgba(x, y), Seq(Seq(red, 127.5, 255.0, 255.0))), s"at $x, $y")
        }
      }
    } finally scope.close()
  }

  private val vertexText =
    """#version 460
      |const vec2 places[3] = vec2[](vec2(-0.8, -0.8), vec2(0.8, -0.8), vec2(0.0, 0.8));    // counter-clockwise, y up
      |layout(location = 0) out vec3 color;
      |void main() {
      |  color = vec3(gl_VertexIndex == 0, gl_VertexIndex == 1, gl_VertexIndex == 2);
      |  gl_Position = vec4(places[gl_VertexIndex], 0.5, 1.0);
      |}""".stripMargin
  private val fragmentText =
    """#version 460
      |layout(location = 0) in vec3 color;
      |layout(location = 0) out vec4 result;
      |void main() { result = vec4(color, 1.0); }""".stripMargin

  deviceTest("a triangle without a window: red at the left, green at the right, blue on top") {
    withScope { scope =>
      val glsl = scope(new ShadercCompiler)
      val picture = scope(new VulkanImage(VulkanImageInfo("triangle/picture", VulkanFormat.Rgba8, 64, 64, target = true)))
      val pixels = scope(new VulkanReadback("triangle/pixels", bytes = 64 * 64 * 4))
      val program = scope(new VulkanProgram("triangle/program", ArraySeq(
        glsl.compile(VulkanShaderStage.Vertex, vertexText, "triangle.vert"),
        glsl.compile(VulkanShaderStage.Fragment, fragmentText, "triangle.frag"))))
      val pass = new VulkanRenderPass("triangle", ArraySeq(VulkanAttachment(picture.whole, VulkanLoad.Clear(0f, 0f, 0f, 1f))))
      val pipeline = program.pipeline(VulkanPipelineState(), pass)
      device.queue.run("triangle") { list =>
        list.render(pass) { render =>
          render.bind(pipeline)
          render.draw(vertices = 3)
        }
        list.read(picture.whole, pixels)
      }
      val rgba: MemorySegment = pixels.await()

      val seen = new VulkanTestPixels(64, 64, rgba.toArray(ValueLayout.JAVA_BYTE)).save("first-triangle")
      for ((x, y) <- seen.all) assert(isNear(seen.rgba(x, y), expected(x, y)), s"at $x, $y")
      assert(seen.rgba(0, 0) == Seq(0, 0, 0, 255))
    }
  }

  private val quadText =
    s"""#version 460
      |${GpuStruct[QuadPush].glsl}
      |layout(push_constant) uniform Push { QuadPush push; };
      |void main() {
      |  Quad quad = push.quads.at[gl_InstanceIndex];
      |  gl_Position = vec4(vec2(quad.x, quad.y) + quad.size * vec2(gl_VertexIndex & 1, gl_VertexIndex >> 1), 0.5, 1.0);
      |}""".stripMargin
  private val whiteText =
    """#version 460
      |layout(location = 0) out vec4 result;
      |void main() { result = vec4(1.0); }""".stripMargin

  cardTest("the GPU chooses what is drawn: the right half of 100 quads, bit for bit the same with the draw count and with its substitutes") { card =>
    val pictures = VulkanIndirectWays.each(card)(chosenByTheGpu)
    for (seen <- pictures; (x, y) <- seen.all) {
      val isDrawn = x >= 32 && isInQuad(x) && isInQuad(63 - y)
      assert(seen.rgba(x, y) == (if (isDrawn) Seq(255, 255, 255, 255) else Seq(0, 0, 0, 255)), s"at $x, $y")
    }
    for (seen <- pictures; (x, y) <- seen.all) assert(seen.isSame(pictures.head, x, y), s"at $x, $y")
  }

  /** the middle of a pixel is in one of the ten quads of a side: each begins 6.4 pixels after the last and has 3.2 */
  private def isInQuad(pixel: Int): Boolean = (pixel + 0.5) % 6.4 < 3.2

  private def chosenByTheGpu(using VulkanDevice): VulkanTestPixels = withScope { scope =>
    val glsl = scope(new ShadercCompiler)
    val picture = scope(new VulkanImage(VulkanImageInfo("quads/picture", VulkanFormat.Rgba8, 64, 64, target = true)))
    val quadProgram = scope(new VulkanProgram("quads/program", ArraySeq(
      glsl.compile(VulkanShaderStage.Vertex, quadText, "quad.vert"),
      glsl.compile(VulkanShaderStage.Fragment, whiteText, "quad.frag"))))
    device.queue.run("clear")(_.render(new VulkanRenderPass("clear", ArraySeq(VulkanAttachment(picture.whole, VulkanLoad.Clear(0f, 0f, 0f, 1f)))))(_ => ()))

    val cullText = s"""#version 460
      |${GpuStruct[CullPush].glsl}
      |layout(local_size_x = 64) in; layout(push_constant) uniform Push { CullPush push; };
      |void main() {
      |  int i = int(gl_GlobalInvocationID.x);
      |  if (i >= push.total || push.quads.at[i].x < 0.0) return;
      |  push.draws.at[atomicAdd(push.count.at[0], 1)] = DrawIndexed(6, 1, 0, 0, i);   // the last one is gl_InstanceIndex
      |}""".stripMargin
    val quads = scope(new VulkanBuffer[Quad]("quads/all", 100))
    val corners = scope(new VulkanIndexBuffer("quads/corners", VulkanIndexType.UInt16, 6))
    val draws = scope(new VulkanBuffer[DrawIndexed]("quads/draws", 100))
    val count = scope(new VulkanBuffer[Int]("quads/count", 1))
    device.uploads.write(quads.all)(i => Quad(x = i % 10 / 5f - 1f, y = i / 10 / 5f - 1f, size = 0.1f))
    device.uploads.write(corners.all)(ArraySeq(0, 1, 2, 2, 1, 3))
    val drawn = new VulkanRenderPass("quads", ArraySeq(VulkanAttachment(picture.whole, VulkanLoad.Keep)))
    val cullProgram = scope(new VulkanProgram("quads/cull", ArraySeq(glsl.compile(VulkanShaderStage.Compute, cullText, "cull.comp"))))
    val quadPipeline = quadProgram.pipeline(VulkanPipelineState(), drawn)
    device.queue.run("quads") { list =>
      list.clearDraws(draws.all, count.all)
      list.writes(draws).writes(count).compute("cull") { compute =>
        compute.bind(cullProgram)
        compute.push(CullPush(quads.address, draws.output, count.output, total = 100))
        compute.dispatch(2, 1, 1)
      }
      list.reads(draws).reads(count).render(drawn) { render =>
        render.bind(quadPipeline)
        render.push(QuadPush(quads.address))
        render.indices(corners.all)
        render.drawIndirect(draws.all, count.all)
      }
    }
    VulkanTestPixels.of(picture.whole)
  }

  /** the shares of the three corners in the middle of a pixel, y up; within half a pixel of an edge it may be drawn or not */
  private def expected(x: Int, y: Int): Seq[Seq[Double]] = {
    val (right, up) = ((x + 0.5) / 32 - 1, 1 - (y + 0.5) / 32)
    val blue = (up + 0.8) / 1.6
    val green = ((right + 0.8) / 0.8 - blue) / 2
    val shares = Seq(1 - blue - green, green, blue)
    val inside = shares.map(share => Math.clamp(share, 0.0, 1.0) * 255) :+ 255.0
    val outside = Seq(0.0, 0.0, 0.0, 255.0)
    if (shares.forall(_ > 0.02)) Seq(inside) else if (shares.exists(_ < -0.02)) Seq(outside) else Seq(inside, outside)
  }

  private def isNear(texel: Seq[Int], allowed: Seq[Seq[Double]]): Boolean =
    allowed.exists(_.lazyZip(texel).forall((a, b) => Math.abs(a - b) < 7))
}


final case class RingsPush(to: GpuStorageImage, size: Int, width: Float) derives GpuStruct

final case class Card(x: Float, y: Float, size: Float) derives GpuStruct

final case class CardsPush(cards: GpuAddress[Card], picture: GpuTexture, linear: GpuSampler) derives GpuStruct

final case class Quad(x: Float, y: Float, size: Float) derives GpuStruct

final case class CullPush(quads: GpuAddress[Quad], draws: GpuOutput[DrawIndexed], count: GpuOutput[Int], total: Int, pad: Pad[4] = Pad()) derives GpuStruct

final case class QuadPush(quads: GpuAddress[Quad]) derives GpuStruct
