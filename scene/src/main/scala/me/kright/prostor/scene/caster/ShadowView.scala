package me.kright.prostor.scene.caster

import me.kright.gametools.pga3d.Pga3dPlane
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.{GpuStruct, Pad}

import scala.collection.immutable.ArraySeq

/** What culling reads of a map of shadows: planes from the origin of the frame, their normals point inwards. There is no near one, for what
 * stands towards the light casts.
 *
 * @param kind   a `ViewKind.bit`
 * @param except the group of `ObjectExtra` that is left out, -1 for none
 * @param lensesCast 0 if the lenses of lamps are left out */
private[scene] final case class ShadowView(left: Pga3dPlane, right: Pga3dPlane, bottom: Pga3dPlane, top: Pga3dPlane, far: Pga3dPlane,
                                           kind: Int, except: Int, lensesCast: Int, pad: Pad[4] = Pad()) derives GpuStruct


private[scene] object ShadowView {
  val glsl: GlslPiece = new GlslPiece("shadow_view", ArraySeq(GpuStruct[ShadowView]),
    """// gives: bool mayCast(ShadowView view, vec3 center, float radius)
      |// never false for a sphere whose shadow reaches the map; the centre is counted from the origin of the frame
      |bool mayCast(ShadowView view, vec3 center, float radius) {
      |  vec4 at = vec4(center, 1.0);
      |  if (min(dot(view.left, at), dot(view.right, at)) < -radius) return false;
      |  return min(min(dot(view.bottom, at), dot(view.top, at)), dot(view.far, at)) >= -radius;
      |}
      |""".stripMargin)
}
