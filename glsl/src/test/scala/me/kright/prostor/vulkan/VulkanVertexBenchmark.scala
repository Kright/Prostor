package me.kright.prostor.vulkan

import me.kright.gametools.matrix.Matrix4d
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.*
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.VK10.*

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** What a mesh of a million triangles costs the GPU, a prepass and shading by its depth, when its vertices are pulled by address and when they
 * come through the vertex input of Vulkan, which the wrapper itself has not. */
object VulkanVertexBenchmark {
  private val rounds = 400

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("cost of vertices", VulkanValidation.Off))
    for (card <- instance.devices if !card.name.startsWith("llvmpipe")) withScope { ofDevice =>
      given device: VulkanDevice = ofDevice(new VulkanDevice(instance, on = card))
      measure(ofDevice(new VertexBenchmarkMeshes))
    }
  }

  private def measure(meshes: VertexBenchmarkMeshes)(using device: VulkanDevice): Unit = {
    val pictures = meshes.kinds.map(meshes.picture)
    assert(pictures.forall(VulkanTestPictures.isSame(_, pictures.head)), "the kinds draw different pictures")
    val covered = pictures.head.grouped(8).count(_.exists(_ != 0))
    println(s"$device: $covered pixels of ${1280 * 800} are drawn")
    println(s"us of the GPU, the median of ${rounds / 2} and the middle half of them")
    for ((name, width, height) <- Seq(("1280x800, 4 samples", 1280, 800), ("the vertices alone, 8x8", 8, 8))) {
      val times = Seq.fill(rounds) {
        val list = device.queue.record("vertices")(list => meshes.kinds.foreach(meshes.draw(list, _, width, height)))
        device.queue.submit(list).await()
        (0 until list.record.rowCount).map(list.record.gpuNsOf(_) / 1e3)
      }.drop(rounds / 2)
      println(name)
      for ((kind, i) <- meshes.kinds.zipWithIndex) {
        def of(row: Int): String = {
          val sorted = times.map(_(2 * i + row)).sorted
          f"${sorted(sorted.size / 2)}%8.1f (${sorted(sorted.size / 4)}%.1f..${sorted(sorted.size * 3 / 4)}%.1f)"
        }

        println(f"  ${kind.name}%-34s prepass ${of(0)}%-28s shading ${of(1)}")
      }
    }
  }
}


/** @param isInput through the vertex input */
final class VertexBenchmarkKind(val name: String, val isInput: Boolean, val prepass: Long, val shading: Long)


final class VertexBenchmarkMeshes(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val glsl = scope(new ShadercCompiler)
  private val mesh = new BenchmarkMesh
  private val indices = scope(new VulkanIndexBuffer("bench/indices", VulkanIndexType.UInt32, mesh.indexCount))
  private val positions = scope(new VulkanBuffer[BenchmarkPosition]("bench/positions", mesh.vertexCount))
  private val surfaces = scope(new VulkanBuffer[BenchmarkSurface]("bench/surfaces", mesh.vertexCount))
  private val places = scope(new VulkanBuffer[BenchmarkPlace]("bench/places", 1))
  device.uploads.write(indices.all)(i => mesh.indices(i))
  device.uploads.write(positions.all) { i =>
    val place = mesh.position(i)
    BenchmarkPosition(place.x.toFloat, place.y.toFloat, place.z.toFloat)
  }
  device.uploads.write(surfaces.all)(i => mesh.surface(i))
  device.uploads.write(places.all)(_ => BenchmarkPlace(positions.address, surfaces.address))
  /** the same bytes in buffers a vertex input may take */
  private val inputs = Seq(positions, surfaces).map { buffer =>
    val usage = VK_BUFFER_USAGE_VERTEX_BUFFER_BIT | VK_BUFFER_USAGE_TRANSFER_DST_BIT
    val copy = scope(new VulkanRawBuffer(s"${buffer.label} of the input", buffer.raw.bytes, usage, VulkanMemory.Gpu))
    device.queue.run("copy")(list => list.copies.buffer(buffer.raw, 0, copy, 0, copy.bytes))
    copy
  }

  private val depth = target("depth", VulkanFormat.D32Float)
  private val color = target("color", VulkanFormat.Rgba16Float)
  private val prepass = new VulkanRenderPass("prepass", ArraySeq.empty, VulkanAttachment(depth, VulkanLoad.ClearDepth(0f)))
  private val shading = new VulkanRenderPass("shading", ArraySeq(VulkanAttachment(color, VulkanLoad.Clear(0f, 0f, 0f, 0f))),
    VulkanAttachment(depth, VulkanLoad.Keep))
  private val resolved = scope(new VulkanImage(VulkanImageInfo("bench/resolved", VulkanFormat.Rgba16Float, 1280, 800, target = true))).whole
  private val resolve = new VulkanRenderPass("resolve", ArraySeq(VulkanAttachment(color, VulkanLoad.Keep, resolve = VulkanResolve.Average(resolved))))
  private val equal = VulkanPipelineState(depthCompare = VulkanCompare.Equal, depthWrite = false)

  /** a plain perspective of an eye at the height of the middle; the depth is `near` over the distance */
  private val toClip = Mat4(Matrix4d(Array[Double](
    1.25, 0, 0, 0,
    0, 2, 0, 0,
    0, 0, 0, 0.1,
    0, 0, -1, 2.4)))

  val kinds: Seq[VertexBenchmarkKind] = Seq(
    kindOf("vertex input", isInput = true, header =
      """layout(location = 0) in vec3 inPosition;
        |#ifdef SHADES
        |layout(location = 1) in ivec2 inNormal;
        |layout(location = 2) in vec2 inUv;
        |#endif""".stripMargin, position = "BenchmarkPosition(inPosition.x, inPosition.y, inPosition.z)",
      surface = "BenchmarkSurface(inNormal.x, inNormal.y, inUv.x, inUv.y)"),
    kindOf("pulled, the address in the push", "", position = "push.positions.at[gl_VertexIndex]", surface = "push.surfaces.at[gl_VertexIndex]"),
    kindOf("pulled, the address in a record", "", position = "push.places.at[gl_InstanceIndex].positions.at[gl_VertexIndex]",
      surface = "push.places.at[gl_InstanceIndex].surfaces.at[gl_VertexIndex]"))

  private val ofPush = programOf("", "push.positions.at[gl_VertexIndex]", "push.surfaces.at[gl_VertexIndex]", shades = true)

  def draw(list: VulkanCommandList, kind: VertexBenchmarkKind, width: Int, height: Int): Unit = {
    for ((pass, pipeline) <- Seq((prepass, kind.prepass), (shading, kind.shading))) {
      list.render(pass, 0, 0, width, height) { render =>
        // for the push alone: the pipeline of the kind takes its place and has the same layout
        render.bind(ofPush.pipeline(VulkanPipelineState(), pass))
        render.push(BenchmarkPush(toClip, positions.address, surfaces.address, places.address))
        render.indices(indices.all)
        vkCmdBindPipeline(render.vk, VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline)
        if (kind.isInput) Using.resource(MemoryStack.stackPush()) { stack =>
          vkCmdBindVertexBuffers(render.vk, 0, stack.longs(inputs(0).handle, inputs(1).handle), stack.longs(0, 0))
        }
        vkCmdDrawIndexed(render.vk, mesh.indexCount, 1, 0, 0, 0)
      }
    }
  }

  def picture(kind: VertexBenchmarkKind): Array[Byte] = {
    device.queue.run("picture") { list =>
      draw(list, kind, 1280, 800)
      list.render(resolve)(_ => ())
    }
    VulkanTestPictures.read(resolved)
  }

  override def close(): Unit = {
    device.queue.waitIdle()
    scope.close()
  }

  private def target(name: String, format: VulkanFormat): VulkanImageView =
    scope(new VulkanImage(VulkanImageInfo(s"bench/$name", format, 1280, 800, samples = 4, target = true))).whole

  private def kindOf(name: String, header: String, position: String, surface: String, isInput: Boolean = false): VertexBenchmarkKind = {
    def pipeline(shades: Boolean): Long = {
      val program = programOf(header, position, surface, shades)
      val state = if (shades) equal else VulkanPipelineState()
      val pass = if (shades) shading else prepass
      if (isInput) inputPipelineOf(program, state, pass.targets) else program.pipeline(state, pass).handle
    }

    new VertexBenchmarkKind(name, isInput, prepass = pipeline(shades = false), shading = pipeline(shades = true))
  }

  /** @param shades false for the depth alone */
  private def programOf(header: String, position: String, surface: String, shades: Boolean): VulkanProgram = {
    val common =
      s"""#version 460
         |${if (shades) "#define SHADES" else ""}
         |${GpuStruct[BenchmarkPush].glsl}
         |layout(push_constant) uniform Push { BenchmarkPush push; };""".stripMargin
    val vertex = glsl.compile(VulkanShaderStage.Vertex,
      s"""$common
         |$header
         |invariant gl_Position;
         |#ifdef SHADES
         |layout(location = 0) out vec3 normal;
         |layout(location = 1) out vec2 uv;
         |#endif
         |void main() {
         |  BenchmarkPosition position = $position;
         |  gl_Position = push.toClip * vec4(position.x, position.y, position.z, 1.0);
         |#ifdef SHADES
         |  BenchmarkSurface surface = $surface;
         |  normal = vec3(unpackSnorm2x16(surface.xy), unpackSnorm2x16(surface.zw).x);
         |  uv = vec2(surface.u, surface.v);
         |#endif
         |}""".stripMargin, "bench.vert")
    val fragment = glsl.compile(VulkanShaderStage.Fragment,
      """#version 460
        |layout(location = 0) in vec3 normal;
        |layout(location = 1) in vec2 uv;
        |layout(location = 0) out vec4 result;
        |void main() { result = vec4((0.5 + 0.5 * dot(normalize(normal), vec3(0.6, 0.0, 0.8))) * vec3(fract(uv * 8.0), 1.0), 1.0); }""".stripMargin, "bench.frag")
    scope(new VulkanProgram("bench/program", if (shades) ArraySeq(vertex, fragment) else ArraySeq(vertex)))
  }

  /** the pipeline of the wrapper but for its vertex input */
  private def inputPipelineOf(program: VulkanProgram, state: VulkanPipelineState, targets: VulkanTargetFormats): Long = {
    val pipeline = VulkanCall.handle("vkCreateGraphicsPipelines") { (stack, made) =>
      val stages = VkPipelineShaderStageCreateInfo.calloc(program.stages.length, stack)
      for ((stage, i) <- program.stages.zipWithIndex) stages.get(i).sType$Default().stage(stage.stage.vk).module(program.modules(i)).pName(stack.UTF8("main"))
      val hasColor = targets.colors.nonEmpty
      val bindings = VkVertexInputBindingDescription.calloc(if (hasColor) 2 else 1, stack)
      bindings.get(0).binding(0).stride(positions.elementBytes)
      if (hasColor) bindings.get(1).binding(1).stride(surfaces.elementBytes)
      val attributes = VkVertexInputAttributeDescription.calloc(if (hasColor) 3 else 1, stack)
      attributes.get(0).location(0).binding(0).format(VK_FORMAT_R32G32B32_SFLOAT)
      if (hasColor) {
        attributes.get(1).location(1).binding(1).format(VK_FORMAT_R32G32_SINT)
        attributes.get(2).location(2).binding(1).format(VK_FORMAT_R32G32_SFLOAT).offset(8)
      }
      val blending = VkPipelineColorBlendAttachmentState.calloc(targets.colors.length, stack)
      if (hasColor) blending.get(0).colorWriteMask(0xf)

      val info = VkGraphicsPipelineCreateInfo.calloc(1, stack).sType$Default()
        .pNext(VkPipelineRenderingCreateInfo.calloc(stack).sType$Default()
          .colorAttachmentCount(targets.colors.length)
          .pColorAttachmentFormats(stack.ints(targets.colors.map(_.vk)*))
          .depthAttachmentFormat(targets.depth.nn.vk))
        .pStages(stages)
        .pVertexInputState(VkPipelineVertexInputStateCreateInfo.calloc(stack).sType$Default()
          .pVertexBindingDescriptions(bindings)
          .pVertexAttributeDescriptions(attributes))
        .pInputAssemblyState(VkPipelineInputAssemblyStateCreateInfo.calloc(stack).sType$Default().topology(VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST))
        .pViewportState(VkPipelineViewportStateCreateInfo.calloc(stack).sType$Default().viewportCount(1).scissorCount(1))
        .pRasterizationState(VkPipelineRasterizationStateCreateInfo.calloc(stack).sType$Default()
          .cullMode(state.cull.vk)
          .frontFace(VK_FRONT_FACE_COUNTER_CLOCKWISE)
          .lineWidth(1f))
        .pMultisampleState(VkPipelineMultisampleStateCreateInfo.calloc(stack).sType$Default().rasterizationSamples(targets.samples))
        .pDepthStencilState(VkPipelineDepthStencilStateCreateInfo.calloc(stack).sType$Default()
          .depthTestEnable(true)
          .depthWriteEnable(state.depthWrite)
          .depthCompareOp(state.depthCompare.vk))
        .pColorBlendState(VkPipelineColorBlendStateCreateInfo.calloc(stack).sType$Default().pAttachments(blending))
        .pDynamicState(VkPipelineDynamicStateCreateInfo.calloc(stack).sType$Default()
          .pDynamicStates(stack.ints(VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR)))
        .layout(device.table.pipelineLayout)
      vkCreateGraphicsPipelines(device.vk, VK_NULL_HANDLE, info, null, made)
    }
    scope.onClose(vkDestroyPipeline(device.vk, pipeline, null))
    pipeline
  }
}
