package me.kright.prostor.scene.question

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.cull.DrawnObject
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq

/** What `pick.frag` reads of a layer beside what all shaders of a scene do.
 *
 * @param leftOut a bit for each object, in `leftOutWords` words; those after them are not left out
 * @param before  the layers in front, `layer` of them */
private[scene] final case class ScenePickData(leftOut: GpuAddress[Int], before: GpuAddress[PickedLayer], leftOutWords: Int, layer: Int) derives GpuStruct


private[scene] object ScenePickData {
  /** of a blended thing: glass is found, the empty corners of a picture on a pane are not */
  private inline val leastAlpha = 0.05
  /** Over the number of an object it makes the bits of a small usual float: neither zero nor one that a card may change. */
  private inline val mark = 1 << DrawnObject.numberBits

  /** -1 for none */
  def objectOf(texel: Float): Int = if (texel == 0) -1 else java.lang.Float.floatToRawIntBits(texel) - mark

  val glsl: GlslPiece = new GlslPiece("scene_pick", ArraySeq(GpuStruct[ScenePickData]),
    s"""// gives: ScenePickData scenePickAt(uvec2 address); bool isLeftOut(ScenePickData asked, int object); float texelOfObject(int object)
       |// gives: int objectOfTexel(vec4 texel); const float leastPickedAlpha
       |layout(buffer_reference, std430, buffer_reference_align = 8) readonly buffer ScenePickDataAt { ScenePickData at; };
       |ScenePickData scenePickAt(uvec2 address) { return ScenePickDataAt(address).at; }
       |bool isLeftOut(ScenePickData asked, int object) {
       |  return object >> 5 < asked.leftOutWords && (asked.leftOut.at[object >> 5] >> (object & 31) & 1) != 0;
       |}
       |float texelOfObject(int object) { return intBitsToFloat(object + $mark); }
       |// -1 for none
       |int objectOfTexel(vec4 texel) { return texel.w == 0.0 ? -1 : floatBitsToInt(texel.w) - $mark; }
       |const float leastPickedAlpha = $leastAlpha;
       |""".stripMargin)
}
