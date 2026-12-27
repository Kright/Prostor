package me.kright.prostor.inspector

import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Draws one mip of one layer of any image into a rectangle of another. The panel says what is black and what is white. */
private[inspector] final class ImagePainter(compiler: ShaderCompiler)(using device: VulkanDevice) extends AutoCloseable {
  private val program = new VulkanProgram("inspector/image_program", ArraySeq(
    compiler.compile(VulkanShaderStage.Vertex, ImagePainter.vertex, "inspector_image.vert"),
    compiler.compile(VulkanShaderStage.Fragment, ImagePainter.fragment, "inspector_image.frag")))

  /** those looked at lately */
  private val resolves = ArrayBuffer[ImageResolve]()

  /** Into a rectangle of `into`, which stays as it was when there is nothing to see. The image may be closed by another thread meanwhile.
   *
   * @param push without the picture
   * @return why there is nothing to see; null if there is */
  def paint(list: VulkanCommandList, into: VulkanRenderPass, x: Int, y: Int, width: Int, height: Int, image: VulkanImage, push: ImagePush): String | Null = {
    try {
      val fault = faultOf(list, image, push.mip, push.layer)
      if (fault == null) paintGood(list, into, x, y, width, height, image, push)
      fault
    } catch {
      case _: IllegalStateException if image.isClosed => ImagePainter.closed
      case e: VulkanException => e.getMessage
    }
  }

  /** images of its own that nobody has asked for since `ns` of `System.nanoTime`, and those of images that are closed */
  def closeUnused(since: Long): Unit = {
    var i = resolves.length - 1
    while (i >= 0) {
      if (resolves(i).usedNs < since || resolves(i).from.isClosed) resolves.remove(i).close()
      i -= 1
    }
  }

  override def close(): Unit = {
    closeUnused(since = Long.MaxValue)
    program.close()
  }

  /** why the list has nothing to show of it; null if it has */
  def faultOf(list: VulkanCommandList, image: VulkanImage, mip: Int, layer: Int): String | Null = {
    if (image.isClosed) ImagePainter.closed
    else if (image.rest != VulkanImageUse.Sampled) "it belongs to a window and no shader reads it"
    else if (image.info.samples > 1 && !image.info.target) "it has several samples and no pass may resolve it"
    else if (!holds(list, image, mip, layer)) "nothing is there: it was not written yet, or the last pass did not store it"
    else null
  }

  private def paintGood(list: VulkanCommandList, into: VulkanRenderPass, x: Int, y: Int, width: Int, height: Int, image: VulkanImage, push: ImagePush): Unit = {
    val picture = sampled(list, image).whole.textureArray
    list.render(into, x, y, width, height) { render =>
      render.bind(program.pipeline(ImagePainter.state, into))
      render.push(push.copy(picture = picture))
      render.draw(vertices = 3)
    }
  }

  /** the pass that resolves goes over all layers at once */
  private def holds(list: VulkanCommandList, image: VulkanImage, mip: Int, layer: Int): Boolean = {
    if (image.info.samples == 1) return list.holds(image, mip, layer)
    var each = 0
    while (each < image.arrayLayers && list.holds(image, mip, each)) each += 1
    each == image.arrayLayers
  }

  private def sampled(list: VulkanCommandList, image: VulkanImage): VulkanImage = {
    if (image.info.samples == 1) return image
    var i = 0
    while (i < resolves.length && (resolves(i).from ne image)) i += 1
    if (i == resolves.length) resolves += new ImageResolve(image)
    val known = resolves(i)
    known.usedNs = System.nanoTime()
    list.render(known.pass)(_ => ())
    known.to
  }
}


private[inspector] object ImagePainter {
  /** a number as it is: it is encoded for a display */
  inline val encoded = 0
  /** in proportion to light */
  inline val linear = 1
  /** a reversed infinite depth, by the logarithm of the distance */
  inline val distance = 2
  /** the numbers of texels from `left` and `top` on, every `taps`-th of them, into a format that holds them */
  inline val raw = 3

  private val closed = "it was closed"

  private val state = VulkanPipelineState()

  private val head =
    s"""#version 460
       |#extension GL_EXT_samplerless_texture_functions : require
       |${GpuStruct[ImagePush].glsl}
       |${VulkanTable.glsl}
       |layout(push_constant) uniform Push { ImagePush push; };
       |
       |// the exponent is all ones; isnan() may be taken away by a driver that expects no NaN
       |bool isBroken(vec3 stored) { return any(equal(floatBitsToUint(stored) & 0x7f800000u, uvec3(0x7f800000u))); }
       |""".stripMargin

  /** The range of an image whose is not told, by a grid of its texels: light is white from four times its mean on, for one sun would make all the rest black. */
  private val vertex = head +
    s"""layout(location = 0) flat out vec2 range;
       |
       |vec2 found() {
       |  const int side = 24;
       |  ivec2 size = textureSize(arrays[push.picture], push.mip).xy;
       |  float least = 1e30, most = 0.0, sum = 0.0;
       |  for (int i = 0; i < side * side; i++) {
       |    vec3 stored = texelFetch(arrays[push.picture], ivec3((2 * ivec2(i % side, i / side) + 1) * size / (2 * side), push.layer), push.mip).rgb;
       |    if (isBroken(stored)) continue;
       |    float value = push.kind == $distance ? stored.r : max(stored.r, max(stored.g, stored.b));
       |    if (value > 0.0) least = min(least, value);
       |    most = max(most, value);
       |    sum += max(value, 0.0);
       |  }
       |  if (most <= 0.0) return vec2(push.from, push.to);
       |  if (push.kind == $distance) return push.factor * vec2(0.98 / most, 1.02 / least);
       |  return vec2(0.0, push.factor * min(most, 4.0 * sum / float(side * side)));
       |}
       |
       |void main() {
       |  range = push.isAutomatic == 1 ? found() : vec2(push.from, push.to);
       |  gl_Position = vec4(gl_VertexIndex == 1 ? 3.0 : -1.0, gl_VertexIndex == 2 ? 3.0 : -1.0, 0.0, 1.0);
       |}
       |""".stripMargin

  private val fragment = head +
    s"""${VulkanSignal.glsl}
       |layout(location = 0) flat in vec2 range;
       |layout(location = 0) out vec4 shown;
       |
       |// whole numbers: a pixel may lie right between two texels, and devices divide differently
       |ivec2 placeOf(ivec2 size, ivec2 tap) {
       |  ivec2 pixel = ivec2(gl_FragCoord.xy) - ivec2(push.left, push.top);
       |  return min((2 * (pixel * push.taps + tap) + 1) * size / (2 * push.taps * ivec2(push.width, push.height)), size - 1);
       |}
       |
       |vec3 look(vec3 stored) {
       |  if (push.channels == 1) stored = stored.rrr;
       |  if (push.channels == 2) stored.b = 0.0;
       |  if (push.kind == $distance) {
       |    float far = log(push.factor / max(stored.r, 1e-30) / range.x) / log(range.y / range.x);
       |    return stored.r <= 0.0 ? vec3(0.0, 0.1, 0.3) : vec3(1.0 - clamp(far, 0.0, 1.0));
       |  }
       |  vec3 share = clamp((stored * push.factor - range.x) / (range.y - range.x), 0.0, 1.0);
       |  return push.kind == $linear ? toSrgb(share) : share;
       |}
       |
       |void main() {
       |  if (push.kind == $raw) {
       |    shown = texelFetch(arrays[push.picture], ivec3(ivec2(push.left, push.top) + push.taps * ivec2(gl_FragCoord.xy), push.layer), push.mip);
       |    return;
       |  }
       |  ivec2 size = textureSize(arrays[push.picture], push.mip).xy;
       |  vec3 sum = vec3(0.0);
       |  for (int i = 0; i < push.taps * push.taps; i++) {
       |    vec3 stored = texelFetch(arrays[push.picture], ivec3(placeOf(size, ivec2(i % push.taps, i / push.taps)), push.layer), push.mip).rgb;
       |    if (isBroken(stored)) {
       |      shown = vec4(1.0, 0.0, 1.0, 1.0);
       |      return;
       |    }
       |    sum += look(stored);
       |  }
       |  shown = vec4(sum / float(push.taps * push.taps), 1.0);
       |}
       |""".stripMargin
}
