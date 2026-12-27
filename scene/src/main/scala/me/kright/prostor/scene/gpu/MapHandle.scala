package me.kright.prostor.scene.gpu

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.SceneGlsl
import me.kright.prostor.vulkan.struct.SampledTexture.{samplerBits, textureBits}

import scala.collection.immutable.ArraySeq

/** A map of a type of one's own is a `SampledTexture`; an image alone is read smooth and repeated. */
private[scene] object MapHandle {
  val glsl: GlslPiece = new GlslPiece("map_handle", ArraySeq.empty,
    s"""// gives: int imageOf(int map); int samplerOf(int map)
       |// takes: scene_push
       |int imageOf(int map) { return int(bitfieldExtract(uint(map), 0, $textureBits)); }
       |int samplerOf(int map) {
       |  int own = int(bitfieldExtract(uint(map), $textureBits, $samplerBits));
       |  return own == 0 ? push.repeating : own - 1;
       |}
       |""".stripMargin, SceneGlsl.push)
}
