package me.kright.prostor.scene

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

import scala.collection.immutable.ArraySeq

/** Which version of its mesh an object shows, as a function of GLSL: `float version(LodObject object, P own)`. 2.25 is the version 2 with
 * a quarter of its samples given to the version 3; more than the last one is the last one. It is asked once for a viewpoint, so all
 * displays, shadows and mirrors show the same. [[LodByError]] is one. */
trait LodRule[P] {
  /** the function, over [[LodRule.glsl]] */
  val glsl: GlslPiece
  val own: GpuStruct[P]

  /** the parameters for this list */
  def write(list: VulkanCommandList): GpuAddress[P]
}


object LodRule {
  private[scene] inline val infinite = "uintBitsToFloat(0x7f800000u)"

  /** what a rule sees */
  val glsl: GlslPiece = new GlslPiece("lod_object", ArraySeq.empty,
    """// gives: struct LodObject; float errorOf(LodObject object, int version)
      |// distance: metres from the viewpoint to the sphere of the object, 0 inside it; pixelAngle: of the finest display, radians
      |// detail: that of the NodeLod, 1 for most; errorOf counts with it
      |struct LodObject { float distance; float radius; float pixelAngle; int chain; float detail; };
      |
      |// metres, times the detail; infinite after the last version
      |float errorOf(LodObject object, int version);
      |""".stripMargin)
}
