package me.kright.prostor.scene.cull

import me.kright.prostor.glsl.{GlslPiece, PackedBits}
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** An element of the lists that culling writes and vertex shaders read, at `placeOf(gl_InstanceIndex)`: the object and the eighths of its
 * samples that belong to the coarser version in the middle of a switch, a whole number of samples. */
final case class DrawnObject(bits: Int) derives GpuStruct, CanEqual


object DrawnObject {
  inline val numberBits = 28
  val objectNumber: PackedBits = PackedBits("the number of an object", shift = 0, count = numberBits)
  val eighths: PackedBits = PackedBits("the eighths of a switch", shift = 28, count = 4)

  /** of the places in the lists, in `gl_InstanceIndex`; the bit above them is for the coarser side of a switch, and multiview promises no more */
  inline val placeBits = 26

  def apply(objectNumber: Int, eighths: Int): DrawnObject = DrawnObject(this.objectNumber(objectNumber) | this.eighths(eighths))

  val glsl: GlslPiece = new GlslPiece("drawn_object", ArraySeq(GpuStruct[DrawnObject]),
    s"""// gives: DrawnObject drawnObject(int object, int eighths); int eighthsOf(DrawnObject drawn); int instanceOfCoarser(int place)
       |// gives: int objectOf(DrawnObject drawn); int placeOf(int instance); ivec2 samplesOwnedBy(int instance, DrawnObject drawn, int samples)
       |// gives: bool isCoarser(int instance)
       |DrawnObject drawnObject(int object, int eighths) { return DrawnObject(object | eighths << ${eighths.shift}); }
       |int objectOf(DrawnObject drawn) { return ${objectNumber.glsl("drawn.bits")}; }
       |int eighthsOf(DrawnObject drawn) { return ${eighths.glsl("drawn.bits")}; }
       |
       |int instanceOfCoarser(int place) { return place | 1 << $placeBits; }
       |int placeOf(int instance) { return instance & ${(1 << placeBits) - 1}; }
       |bool isCoarser(int instance) { return (instance >> $placeBits) != 0; }
       |
       |// of so many a pixel, from x on, before y: the finer version has the first ones, the coarser the rest, and what does not switch has all
       |ivec2 samplesOwnedBy(int instance, DrawnObject drawn, int samples) {
       |  int ofFiner = samples - eighthsOf(drawn) * samples / 8;
       |  return isCoarser(instance) ? ivec2(ofFiner, samples) : ivec2(0, ofFiner);
       |}
       |""".stripMargin)
}
