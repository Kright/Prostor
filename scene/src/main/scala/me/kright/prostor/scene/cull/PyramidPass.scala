package me.kright.prostor.scene.cull

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.view.{HdrPicture, ViewGlsl, ViewGroup}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.computeProgram
import me.kright.prostor.vulkan.struct.{GpuStruct, IVec2}
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanCommandList, VulkanDevice}

import scala.collection.immutable.ArraySeq

/** Finds the farthest depths of what is drawn already, out of the resolved depth of the picture. */
private[scene] final class PyramidPass(compiler: ShaderCompiler)(using VulkanDevice) extends AutoCloseable {
  private val program = compiler.computeProgram("scene/pyramid", PyramidPass.shader)

  /** @param groups rectangles of `picture`, as large as those that `pyramid` is made for */
  def record(list: VulkanCommandList, pyramid: DepthPyramid, picture: HdrPicture, groups: ArraySeq[ViewGroup]): Unit = {
    FastRange.cfor(0, _ < DepthPyramid.levels, _ + PyramidPass.levelsAtOnce)(first => record(list, pyramid, picture, groups, first))
  }

  override def close(): Unit = program.close()

  /** the levels from `first` on, out of the one before it */
  private def record(list: VulkanCommandList, pyramid: DepthPyramid, picture: HdrPicture, groups: ArraySeq[ViewGroup], first: Int): Unit = {
    val parts = pyramid.parts
    for (layer <- FastRange(parts.length)) {
      FastRange.cfor(first, _ < first + PyramidPass.levelsAtOnce, _ + 1)(level => list.writes(parts(layer)(level)))
    }
    list.compute("pyramid") { compute =>
      compute.bind(program)
      var layer = 0
      for (display <- FastRange(groups.length)) {
        val group = groups(display)
        val width = Math.ceilDiv(group.width, 1 << first)
        val height = Math.ceilDiv(group.height, 1 << first)
        for (eye <- FastRange(group.cameras.length)) {
          val to = parts(layer)
          compute.push(PyramidPush(
            corner = IVec2(if (first == 0) group.x else 0, if (first == 0) group.y else 0),
            size = IVec2(width, height),
            from = if (first == 0) picture.resolvedDepth.whole.textureArray else to(first - 1).textureArray,
            layer = if (first == 0) eye else 0,
            to0 = to(first).storage,
            to1 = to(first + 1).storage,
            to2 = to(first + 2).storage,
            to3 = to(first + 3).storage))
          compute.dispatch(Math.ceilDiv(width, PyramidPass.texelsOfGroup), Math.ceilDiv(height, PyramidPass.texelsOfGroup), 1)
          layer += 1
        }
      }
    }
  }
}


private[scene] object PyramidPass {
  private inline val levelsAtOnce = 4
  /** of `from`, each way */
  private inline val texelsOfGroup = 1 << levelsAtOnce

  val shader: GlslPiece = new GlslPiece("pyramid", ArraySeq(GpuStruct[PyramidPush]),
    s"""// gives: void main()
       |// takes: table
       |#extension GL_EXT_samplerless_texture_functions : require
       |layout(local_size_x = ${texelsOfGroup / 2}, local_size_y = ${texelsOfGroup / 2}) in;
       |layout(push_constant) uniform Push { PyramidPush push; };
       |shared float farthest[${texelsOfGroup / 2}][${texelsOfGroup / 2}];
       |
       |float depthAt(ivec2 texel) {
       |  return all(lessThan(texel, push.size)) ? texelFetch(arrays[push.from], ivec3(push.corner + texel, push.layer), 0).r : 1.0;
       |}
       |
       |float farthestOf(float a, float b, float c, float d) { return min(min(a, b), min(c, d)); }
       |
       |void main() {
       |  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
       |  ivec2 place = ivec2(gl_LocalInvocationID.xy);
       |  float depth = farthestOf(depthAt(2 * texel), depthAt(2 * texel + ivec2(1, 0)), depthAt(2 * texel + ivec2(0, 1)), depthAt(2 * texel + 1));
       |  imageStore(storages[push.to0], texel, vec4(depth));
       |  farthest[place.y][place.x] = depth;
       |  barrier();
       |  for (int step = 1; step < ${texelsOfGroup / 2}; step *= 2) {
       |    if (all(equal(place % (2 * step), ivec2(0)))) {
       |      depth = farthestOf(depth, farthest[place.y][place.x + step], farthest[place.y + step][place.x], farthest[place.y + step][place.x + step]);
       |      farthest[place.y][place.x] = depth;
       |      int to = step == 1 ? push.to1 : step == 2 ? push.to2 : push.to3;
       |      imageStore(storages[to], texel / (2 * step), vec4(depth));
       |    }
       |    barrier();
       |  }
       |}
       |""".stripMargin, ViewGlsl.table)
}
