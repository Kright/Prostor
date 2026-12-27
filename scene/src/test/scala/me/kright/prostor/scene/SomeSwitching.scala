package me.kright.prostor.scene

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

import scala.collection.immutable.ArraySeq

/** Versions by their error of a pixel, and any `share` of the objects in the middle of a switch, wherever they are: to the next version, or
 * from the last but one. */
final class SomeSwitching extends LodRule[SwitchShare] {
  var share = 0.0
  var isHard = false

  override val own: GpuStruct[SwitchShare] = GpuStruct[SwitchShare]

  override val glsl: GlslPiece = new GlslPiece("some_switching", ArraySeq.empty,
    """float version(LodObject object, SwitchShare own) {
      |  float allowed = object.distance * object.pixelAngle * own.pixels;
      |  int i = 0;
      |  while (errorOf(object, i + 1) <= allowed) i++;
      |  float chance = fract(object.distance * 97.31);
      |  if (chance >= own.share) return float(i);
      |  if (isinf(errorOf(object, i + 1))) i--;
      |  float given = 0.125 + 0.75 * chance / own.share;    // one to three samples of four
      |  return float(i) + (own.isHard != 0 ? step(0.5, given) : given);
      |}
      |""".stripMargin, LodRule.glsl)

  override def write(list: VulkanCommandList): GpuAddress[SwitchShare] = list.write(SwitchShare(1, share.toFloat, if (isHard) 1 else 0))
}
