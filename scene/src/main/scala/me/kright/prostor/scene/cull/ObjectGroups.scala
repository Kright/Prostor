package me.kright.prostor.scene.cull

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.VulkanComputeCommands

import scala.collection.immutable.ArraySeq

/** Objects go through culling by 64 neighbours, a group of a shader each. */
private[prostor] object ObjectGroups {
  inline val size = 64
  /** in x; a device takes 65 535 at least in each direction, too few for all objects of a large scene in one */
  private inline val inRow = 4096

  def countFor(objects: Int): Int = Math.ceilDiv(objects, size)

  /** a shader over all objects, `times` over */
  def dispatch(compute: VulkanComputeCommands, objects: Int, times: Int = 1): Unit = {
    dispatchGroups(compute, countFor(objects), times)
  }

  /** the same for what is counted in groups */
  def dispatchGroups(compute: VulkanComputeCommands, groups: Int, times: Int = 1): Unit =
    compute.dispatch(Math.min(groups, inRow), Math.ceilDiv(groups, inRow), times)

  /** whether the bit of a place is set: a function for a text that needs it */
  val isIn: String = "bool isIn(uvec2 places, int place) { return (places[place >> 5] >> (place & 31) & 1u) != 0u; }"

  /** the last groups and objects may be past the end */
  val glsl: GlslPiece = new GlslPiece("object_groups", ArraySeq.empty,
    s"""// gives: int groupNumber(); int groupsFor(int objects); int objectNumber(); int placeInGroup()
       |layout(local_size_x = $size) in;
       |int groupNumber() { return int(gl_WorkGroupID.x + gl_WorkGroupID.y * $inRow); }
       |int groupsFor(int objects) { return (objects + ${size - 1}) / $size; }
       |int placeInGroup() { return int(gl_LocalInvocationIndex); }
       |int objectNumber() { return groupNumber() * $size + placeInGroup(); }
       |""".stripMargin)
}
