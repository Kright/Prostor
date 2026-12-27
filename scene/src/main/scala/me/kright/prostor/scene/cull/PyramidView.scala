package me.kright.prostor.scene.cull

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{Camera, ViewGlsl, ViewGroup}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.{GpuStruct, Pad}

import scala.collection.immutable.ArraySeq

/** An eye of a display, for the question whether a sphere is behind what a [[DepthPyramid]] holds.
 *
 * @param eye    from the origin of the frame
 * @param perX   pixels for a slope of 1
 * @param left   pixels from the axis of the view to the left edge, negative as a rule; `top` is positive
 * @param width  of the display in pixels
 * @param layer  of the pyramid
 * @param far    as in `GpuView` */
private[scene] final case class PyramidView(eye: Pga3dVector, near: Float, right: Pga3dVector, perX: Float, up: Pga3dVector, perY: Float, ahead: Pga3dVector, layer: Int,
                                            left: Float, top: Float, width: Int, height: Int, far: Float, pad0: Pad[12]) derives GpuStruct


private[scene] object PyramidView {
  /** texels that are read of a level, each way at most */
  private inline val texels = 4
  val none: ArraySeq[PyramidView] = ArraySeq.empty

  /** in the order of [[CullView.of]]
   *
   * @param origin of the viewpoint */
  def of(groups: ArraySeq[ViewGroup], origin: Pga3dPoint): ArraySeq[PyramidView] = {
    val views = ArraySeq.newBuilder[PyramidView]
    var layer = 0
    for (i <- FastRange(groups.length)) {
      val cameras = groups(i).cameras
      for (eye <- FastRange(cameras.length)) {
        views += PyramidView(cameras(eye), groups(i), origin, layer)
        layer += 1
      }
    }
    views.result()
  }

  private def apply(camera: Camera, group: ViewGroup, origin: Pga3dPoint, layer: Int): PyramidView = {
    val window = camera.window
    val (perX, perY) = (group.width / window.width, group.height / window.height)
    PyramidView(
      eye = camera.eye - origin, near = camera.near.toFloat,
      right = camera.axisRight, perX = perX.toFloat,
      up = camera.axisUp, perY = perY.toFloat,
      ahead = camera.axisForward, layer = layer,
      left = (window.left * perX).toFloat, top = (window.top * perY).toFloat,
      width = group.width, height = group.height, far = camera.depthOfFar.toFloat, pad0 = Pad())
  }

  val glsl: GlslPiece = new GlslPiece("pyramid_view", ArraySeq(GpuStruct[PyramidView]),
    s"""// gives: bool isBehind(PyramidView view, int pyramid, vec3 center, float radius)
       |// takes: table
       |#extension GL_EXT_samplerless_texture_functions : require
       |// of the two lines from the eye that touch a circle before it; one that floats turn past a right angle is infinite
       |vec2 slopesOf(float aside, float ahead, float radius) {
       |  float way = sqrt(aside * aside + (ahead - radius) * (ahead + radius));
       |  return vec2(aside * way - ahead * radius, aside * way + ahead * radius) /
       |    max(vec2(ahead * way + radius * aside, ahead * way - radius * aside), 1e-20);
       |}
       |
       |// never true for a sphere of which a pixel sees something; the centre is counted from the origin of the frame
       |bool isBehind(PyramidView view, int pyramid, vec3 center, float radius) {
       |  vec3 to = center - view.eye;
       |  // for what floats lose here and in the vertices
       |  float reach = radius + 2e-6 * (length(to) + radius);
       |  float ahead = dot(view.ahead, to);
       |  float nearest = ahead - reach;
       |  if (nearest <= view.near) return false;
       |
       |  vec2 across = slopesOf(dot(view.right, to), ahead, reach) * view.perX - view.left;
       |  vec2 down = view.top - slopesOf(dot(view.up, to), ahead, reach).yx * view.perY;
       |  vec2 lastPixel = vec2(view.width - 1, view.height - 1);
       |  const float margin = 1.0 / 16.0;
       |  ivec2 first = ivec2(clamp(floor(vec2(across.x, down.x) - margin), vec2(0.0), lastPixel));
       |  ivec2 last = ivec2(clamp(floor(vec2(across.y, down.y) + margin), vec2(0.0), lastPixel));
       |  int level = 1;
       |  while (level < ${DepthPyramid.levels} && any(greaterThanEqual((last >> level) - (first >> level), ivec2($texels)))) level++;
       |
       |  float depth = view.near / nearest * (1.0 + 1e-5) - view.far;
       |  for (int y = first.y >> level; y <= last.y >> level; y++) {
       |    for (int x = first.x >> level; x <= last.x >> level; x++) {
       |      if (texelFetch(arrays[pyramid], ivec3(x, y, view.layer), level - 1).r <= depth) return false;
       |    }
       |  }
       |  return true;
       |}
       |""".stripMargin, ViewGlsl.table)
}
