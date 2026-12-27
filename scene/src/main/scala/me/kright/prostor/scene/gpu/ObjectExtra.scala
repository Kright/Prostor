package me.kright.prostor.scene.gpu

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** What the colour pass alone reads of an object.
 *
 * @param emission a factor on that of the material
 * @param group what a map of shadows may leave out: the tree the object belongs to, or a part of it, see [[Scene.groupOf]]
 * @param lens   whose light it glows with instead of `emission` cd/m² of its material, a number for `lensGlow` of the [[SceneLighting]]; -1 for none
 * @param colors from the number of a vertex to that of its colour; [[ObjectExtra.noColors]] for a mesh without them */
final case class ObjectExtra(emission: Float, group: Int, lens: Int, colors: Int) derives GpuStruct, CanEqual


object ObjectExtra {
  /** no shift: vertices and colours are fewer than 2³¹ */
  inline val noColors = Int.MinValue

  val glsl: GlslPiece = new GlslPiece("object_extra", ArraySeq(GpuStruct[ObjectExtra]),
    "// gives: bool hasColors(ObjectExtra extra)\nbool hasColors(ObjectExtra extra) { return extra.colors != (1 << 31); }\n")
}
