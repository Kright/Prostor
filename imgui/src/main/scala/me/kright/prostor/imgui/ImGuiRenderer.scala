package me.kright.prostor.imgui

import imgui.{ImDrawData, ImVec4}
import me.kright.gametools.util.closeOnFailure
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

import java.lang.foreign.MemorySegment
import java.nio.ByteBuffer
import scala.collection.immutable.ArraySeq

/** Records the lists of ImGui. Vertices and indices lie in the memory of the list they are drawn by, so nothing is kept from frame to frame. */
private[imgui] final class ImGuiRenderer(label: String, compiler: ShaderCompiler, targets: VulkanTargetFormats)(using device: VulkanDevice) extends AutoCloseable {
  require(ImDrawData.sizeOfImDrawVert() == GpuStruct.sizeOf[ImGuiVertex] && ImDrawData.sizeOfImDrawIdx() == ImGuiRenderer.indexBytes,
    s"$label: this build of ImGui has vertices of ${ImDrawData.sizeOfImDrawVert()} bytes and indices of ${ImDrawData.sizeOfImDrawIdx()}")

  private val program = new VulkanProgram(s"$label/program", ArraySeq(
    compiler.compile(VulkanShaderStage.Vertex, ImGuiRenderer.vertexText, "imgui.vert"),
    compiler.compile(VulkanShaderStage.Fragment, ImGuiRenderer.fragmentText, "imgui.frag")))
  program.closeOnFailure(program.pipeline(ImGuiRenderer.state, targets))
  private val clamped = device.samplers(VulkanSamplerInfo(VulkanFilter.Trilinear, VulkanWrap.ClampToEdge, VulkanWrap.ClampToEdge))

  private val clip = new ImVec4
  /** the binding copies a list into a buffer of its own, one for all until it needs a longer one */
  private var ofBinding: ByteBuffer | Null = null
  private var ofBindingBytes = MemorySegment.NULL

  def draw(list: VulkanCommandList, render: VulkanRenderCommands, data: ImDrawData, signal: VulkanSignal, paper: Float): Unit = {
    signal.requireIn(render.targets, label)
    if (data.getTotalIdxCount == 0 || data.getDisplaySizeX <= 0f || data.getDisplaySizeY <= 0f) return
    val vertices = writeVertices(list, data)
    val indices = writeIndices(list, data)

    render.bind(program.pipeline(ImGuiRenderer.state, render.targets))
    var firstVertex, firstIndex, i = 0
    while (i < data.getCmdListsCount) {
      var command = 0
      while (command < data.getCmdListCmdBufferSize(i)) {
        draw(render, data, i, command, vertices, indices, firstVertex, firstIndex, signal, paper)
        command += 1
      }
      firstVertex += data.getCmdListVtxBufferSize(i)
      firstIndex += data.getCmdListIdxBufferSize(i)
      i += 1
    }
  }

  override def close(): Unit = program.close()

  private def draw(render: VulkanRenderCommands, data: ImDrawData, list: Int, command: Int, vertices: GpuAddress[ImGuiVertex], indices: GpuAddress[Int],
                   firstVertex: Int, firstIndex: Int, signal: VulkanSignal, paper: Float): Unit = {
    val count = data.getCmdListCmdBufferElemCount(list, command)
    data.getCmdListCmdBufferClipRect(clip, list, command)
    if (count == 0 || clip.z <= clip.x || clip.w <= clip.y) return

    val texture = data.getCmdListCmdBufferTextureId(list, command)
    render.push(ImGuiPush(
      vertices, indices,
      width = data.getDisplaySizeX, height = data.getDisplaySizeY,
      left = clip.x, top = clip.y, right = clip.z, bottom = clip.w,
      firstVertex = firstVertex + data.getCmdListCmdBufferVtxOffset(list, command),
      picture = ImGuiTexture.handleOf(texture),
      clamped = clamped,
      isLinear = if (ImGuiTexture.isLinear(texture)) 1 else 0,
      signal = signal.ordinal,
      paper = paper))
    render.draw(count, firstVertex = firstIndex + data.getCmdListCmdBufferIdxOffset(list, command))
  }

  private def writeVertices(list: VulkanCommandList, data: ImDrawData): GpuAddress[ImGuiVertex] = {
    val address = list.takeTransient(GpuStruct[ImGuiVertex], data.getTotalVtxCount)
    var offset = list.transients.offset
    var i = 0
    while (i < data.getCmdListsCount) {
      offset += copy(data.getCmdListVtxBufferData(i), list.transients.segment, offset)
      i += 1
    }
    GpuAddress(address)
  }

  private def writeIndices(list: VulkanCommandList, data: ImDrawData): GpuAddress[Int] = {
    val address = list.takeTransient(GpuStruct[Int], (data.getTotalIdxCount + 1) / 2)
    var offset = list.transients.offset
    var i = 0
    while (i < data.getCmdListsCount) {
      offset += copy(data.getCmdListIdxBufferData(i), list.transients.segment, offset)
      i += 1
    }
    GpuAddress(address)
  }

  /** @return the bytes copied */
  private def copy(from: ByteBuffer, to: MemorySegment, offset: Long): Long = {
    if (from ne ofBinding) {
      ofBinding = from
      ofBindingBytes = MemorySegment.ofBuffer(from.duplicate().clear())
    }
    MemorySegment.copy(ofBindingBytes, 0L, to, offset, from.limit())
    from.limit()
  }
}


private object ImGuiRenderer {
  private inline val indexBytes = 2

  private val state = VulkanPipelineState(VulkanCull.None, VulkanCompare.Always, depthWrite = false, blend = VulkanBlend.Alpha)

  private val push =
    s"""#version 460
       |${GpuStruct[ImGuiPush].glsl}
       |layout(push_constant) uniform Push { ImGuiPush push; };
       |""".stripMargin

  private val vertexText = push +
    """layout(location = 0) out vec2 uv;
      |layout(location = 1) out vec2 place;
      |layout(location = 2) out vec4 color;
      |void main() {
      |  int pair = push.indices.at[gl_VertexIndex >> 1];
      |  int index = (pair >> ((gl_VertexIndex & 1) << 4)) & 0xffff;
      |  ImGuiVertex corner = push.vertices.at[push.firstVertex + index];
      |  uv = vec2(corner.u, corner.v);
      |  place = vec2(corner.x, corner.y);
      |  color = unpackUnorm4x8(corner.color);
      |  gl_Position = vec4(place.x / push.width * 2.0 - 1.0, 1.0 - place.y / push.height * 2.0, 0.0, 1.0);
      |}""".stripMargin

  // clipped here and not by a scissor, which would be left to the draws after these and must know where the rectangle of the pass is
  private val fragmentText = push + VulkanTable.glsl + VulkanSignal.glsl +
    """layout(location = 0) in vec2 uv;
      |layout(location = 1) in vec2 place;
      |layout(location = 2) in vec4 color;
      |layout(location = 0) out vec4 result;
      |void main() {
      |  vec4 texel = texture(sampler2D(textures[push.picture], samplers[push.clamped]), uv);
      |  if (place.x < push.left || place.y < push.top || place.x >= push.right || place.y >= push.bottom) discard;
      |  if (push.isLinear == 1) texel.rgb = toSrgb(texel.rgb);
      |  result = color * texel;
      |  result.rgb = pageSignal(push.signal, result.rgb, push.paper);
      |}""".stripMargin
}
