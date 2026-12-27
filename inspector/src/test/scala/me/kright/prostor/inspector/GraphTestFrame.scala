package me.kright.prostor.inspector

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.*
import org.lwjgl.vulkan.VK10.vkCmdClearColorImage
import org.lwjgl.vulkan.{VkClearColorValue, VkImageSubresourceRange}

import scala.collection.immutable.ArraySeq

/** A frame of all kinds of rows, in two lists. `world/color` is red after the first pass and green in its left half after the second. */
final class GraphTestFrame(glsl: ShaderCompiler)(using val device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private var pictures = new GraphTestPictures(size = 64)

  val table: VulkanImage = scope(new VulkanImage(VulkanImageInfo("sky/table", VulkanFormat.Rgba16Float, 16, 8, storage = true)))
  val glare: VulkanImage = scope(new VulkanImage(VulkanImageInfo("glare/levels", VulkanFormat.Rgba16Float, 32, 32, mipLevels = 3, storage = true)))
  private val mips = ArraySeq.tabulate(3)(mip => glare.view(mips = mip to mip))
  val own: VulkanImage = scope(new VulkanImage(VulkanImageInfo("own/image", VulkanFormat.Rgba8, 32, 32)))
  /** made once, long before the frame */
  private val textures = ArraySeq.tabulate(5)(i => scope(new VulkanImage(VulkanImageInfo(s"textures/$i", VulkanFormat.Rgba8, 8, 8))))
  for (texture <- textures) device.uploads.writeImage(texture)(_.fill(120))
  private val Seq(places, seen, drawn, counts) = Seq("places", "seen", "drawn", "counts").map(name => scope(new VulkanBuffer[Int](s"scene/$name", 256)))
  private val chosen = scope(new VulkanReadback("scene/chosen", 1024))
  device.queue.flush()

  private val filler = scope(new VulkanProgram("test/fill", ArraySeq(glsl.compile(VulkanShaderStage.Compute,
    s"""#version 460
       |#extension GL_EXT_samplerless_texture_functions : require
       |${GpuStruct[GraphFillPush].glsl}
       |${VulkanTable.glsl}
       |layout(local_size_x = 8, local_size_y = 8) in;
       |layout(push_constant) uniform Push { GraphFillPush push; };
       |void main() { imageStore(storages[push.to], ivec2(gl_GlobalInvocationID.xy), texelFetch(textures[push.from], ivec2(0), 0)); }""".stripMargin, "fill.comp"))))
  private val mover = scope(new VulkanProgram("test/move", ArraySeq(glsl.compile(VulkanShaderStage.Compute,
    s"""#version 460
       |${GpuStruct[GraphMovePush].glsl}
       |layout(local_size_x = 1) in;
       |layout(push_constant) uniform Push { GraphMovePush push; };
       |void main() { push.to.at[0] = push.from.at[0]; }""".stripMargin, "move.comp"))))
  private val shower = scope(new VulkanProgram("test/show", ArraySeq(
    glsl.compile(VulkanShaderStage.Vertex,
      "#version 460\nvoid main() { gl_Position = vec4(gl_VertexIndex == 1 ? 3.0 : -1.0, gl_VertexIndex == 2 ? 3.0 : -1.0, 0.5, 1.0); }", "show.vert"),
    glsl.compile(VulkanShaderStage.Fragment,
      s"""#version 460
         |#extension GL_EXT_samplerless_texture_functions : require
         |${GpuStruct[GraphShowPush].glsl}
         |${VulkanTable.glsl}
         |layout(push_constant) uniform Push { GraphShowPush push; };
         |layout(location = 0) out vec4 result;
         |void main() { result = texelFetch(textures[push.first], ivec2(0), 0) + texelFetch(textures[push.second], ivec2(0), 0); }""".stripMargin, "show.frag"))))

  def world: VulkanImage = pictures.color

  /** of the light in the left half of `world/color` after `world/half`, from 0 to 1 */
  var halfBlue = 0f

  /** makes the images of the size anew, as a resized window does */
  def resize(size: Int): Unit = {
    pictures.close()
    pictures = new GraphTestPictures(size)
  }

  /** a list before that of the frame */
  def recordEarly(list: VulkanCommandList): Unit = fill(list, "sky/table", from = textures(2).whole, to = table.whole)

  def record(list: VulkanCommandList): Unit = {
    list.scope("scene") {
      list.copy(places.all, seen.all)
      move(list, "choose", seen, drawn)
      list.writes(drawn).compute("move") { compute =>
        compute.bind(mover)
        compute.push(GraphMovePush(counts.address, drawn.output))
        compute.dispatch(1, 1, 1)
      }
      list.reads(drawn).render(pictures.first)(show(_, pictures.first, textures(0), textures(1)))
    }
    list.render(pictures.half(halfBlue), 0, 0, pictures.shown.info.width / 2, pictures.shown.info.height)(_ => ())
    list.scope("own") {
      list.scope("clear") {
        list.use(own.whole, VulkanImageUse.CopyDestination)
        clearOwn(list)
      }
    }
    fill(list, "glare/level", from = pictures.resolved.whole, to = mips(0))
    fill(list, "glare/level", from = mips(0), to = mips(1))
    fill(list, "glare/level", from = mips(1), to = mips(2))
    list.render(pictures.tone)(show(_, pictures.tone, table, glare))
    list.blit(pictures.shown.whole, pictures.copy.whole)
    list.read(drawn.all, chosen)
  }

  /** both lists and the uploads as one frame of `frames` */
  def run(frames: VulkanFrames)(after: VulkanCommandList => Unit = _ => ()): VulkanTicket = {
    device.uploads.write(places.all)(i => i)
    device.queue.run("early")(recordEarly)
    frames.frame { list =>
      record(list)
      after(list)
    }
  }

  override def close(): Unit = {
    pictures.close()
    scope.close()
  }

  private def fill(list: VulkanCommandList, label: String, from: VulkanImageView, to: VulkanImageView): Unit = {
    list.writes(to).compute(label) { compute =>
      compute.bind(filler)
      compute.push(GraphFillPush(from.texture, to.storage))
      compute.dispatch(4, 4, 1)
    }
  }

  private def move(list: VulkanCommandList, label: String, from: VulkanBuffer[Int], to: VulkanBuffer[Int]): Unit = {
    list.reads(from).writes(to).compute(label) { compute =>
      compute.bind(mover)
      compute.push(GraphMovePush(from.address, to.output))
      compute.dispatch(1, 1, 1)
    }
  }

  private def show(render: VulkanRenderCommands, pass: VulkanRenderPass, first: VulkanImage, second: VulkanImage): Unit = {
    render.bind(shower.pipeline(VulkanPipelineState(), pass))
    render.push(GraphShowPush(first.whole.texture, second.whole.texture))
    // outside of the picture, for the colours are those of the clears
    render.draw(vertices = 3, firstVertex = 3)
  }

  private def clearOwn(list: VulkanCommandList): Unit = scala.util.Using.resource(org.lwjgl.system.MemoryStack.stackPush()) { stack =>
    val color = VkClearColorValue.calloc(stack).float32(0, 1f).float32(1, 1f).float32(3, 1f)
    val range = VkImageSubresourceRange.calloc(stack).set(own.aspect, 0, 1, 0, 1)
    vkCmdClearColorImage(list.vk, own.handle, VulkanImageUse.CopyDestination.layout, color, range)
  }
}


/** the images of a size, with the passes into them */
private final class GraphTestPictures(size: Int)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val color: VulkanImage = target("world/color", VulkanFormat.Rgba8, samples = 4)
  val depth: VulkanImage = target("world/depth", VulkanFormat.D32Float, samples = 4)
  val resolved: VulkanImage = target("world/resolved", VulkanFormat.Rgba8, samples = 1)
  val shown: VulkanImage = target("world/shown", VulkanFormat.Rgba8, samples = 1)
  val copy: VulkanImage = target("world/copy", VulkanFormat.Rgba8, samples = 1)

  val first = new VulkanRenderPass("world", ArraySeq(VulkanAttachment(color.whole, VulkanLoad.Clear(1f, 0f, 0f, 1f))),
    VulkanAttachment(depth.whole, VulkanLoad.ClearDepth(0.01f)))
  def half(blue: Float) = new VulkanRenderPass("world/half", ArraySeq(VulkanAttachment(color.whole, VulkanLoad.Clear(0f, 1f, blue, 1f), resolve = VulkanResolve.Average(resolved.whole))),
    VulkanAttachment(depth.whole, VulkanLoad.Keep, store = false))
  val tone = new VulkanRenderPass("tone", ArraySeq(VulkanAttachment(shown.whole, VulkanLoad.Clear(0.5f, 0.5f, 0.5f, 1f))))

  private def target(label: String, format: VulkanFormat, samples: Int): VulkanImage =
    scope(new VulkanImage(VulkanImageInfo(label, format, size, size, samples = samples, target = true)))

  override def close(): Unit = scope.close()
}


private final case class GraphFillPush(from: GpuTexture, to: GpuStorageImage) derives GpuStruct

private final case class GraphMovePush(from: GpuAddress[Int], to: GpuOutput[Int]) derives GpuStruct

private final case class GraphShowPush(first: GpuTexture, second: GpuTexture) derives GpuStruct
