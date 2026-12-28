package me.kright.prostor.nature.scatter

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** Far from the eye only the larger ones of what is scattered are drawn, each a little larger still. How far one is drawn follows from its scale alone, so nobody has to tell the card. */
private[nature] object Thinning {
  /** scales, each as likely as another */
  inline val least = 0.7
  inline val most = 1.3
  /** the scale over which a class begins, half of what is left each time, and the share of the way to the end to which it is drawn */
  val classes: ArraySeq[(over: Double, reach: Double)] = ArraySeq((least, 0.2), (1.0, 0.35), (1.15, 0.6), (1.225, 1.0))

  def classOf(scale: Double): Int = classes.lastIndexWhere(scale >= _.over)

  /** `sizeAfar`: what a thing is to be multiplied by, 0 from where it is not drawn */
  val glsl: GlslPiece = new GlslPiece("nature_thinning", ArraySeq(GpuStruct[ScatterEye]),
    s"""// gives: float sizeAfar(ScatterEyeAt eye, vec2 p, float scale)
       |// p: x and z in the world of its foot
       |float sizeAfar(ScatterEyeAt eye, vec2 p, float scale) {
       |  float share = distance(p, vec2(eye.at[0].x, eye.at[0].z)) / eye.at[0].end;
       |  float reach = scale >= ${classes(3).over} ? 1.0 : scale >= ${classes(2).over} ? ${classes(2).reach} : scale >= ${classes(1).over} ? ${classes(1).reach} : ${classes(0).reach};
       |  float grown = 1.0 + 0.15 * smoothstep(0.15, 0.2, share) + 0.2 * smoothstep(0.26, 0.35, share) + 0.25 * smoothstep(0.45, 0.6, share);
       |  return grown * (1.0 - smoothstep(0.8 * reach, 0.98 * reach, share));
       |}
       |""".stripMargin)
}
