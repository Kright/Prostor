package me.kright.prostor.scene.cull

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.{computeProgram, LodVersion, SceneDraws}
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** Writes a command for each object of a list that the CPU has made, of the blended ones in their order, after the pass that culls. */
private[scene] final class BlendedPass(compiler: ShaderCompiler)(using VulkanDevice) extends AutoCloseable {
  private val program = compiler.computeProgram("scene/blended", BlendedPass.shader)

  def record(list: VulkanCommandList, draws: SceneDraws, drawn: GpuAddress[DrawnObject], inList: Int, commands: VulkanBuffer[DrawIndexed]): Unit = {
    val chosen = draws.selection.chosen.buffer
    val versions = draws.selection.buffers.versions
    val seen = draws.seen.buffer
    list.reads(versions).reads(chosen).reads(seen).writes(commands).compute("blended") { compute =>
      compute.bind(program)
      compute.push(BlendedPush(
        chosen = chosen.address,
        versions = versions.address,
        seen = seen.address,
        drawn = drawn,
        commands = commands.output,
        lists = draws.listCount,
        inList = inList,
        samples = draws.samples,
        allLists = draws.allLists))
      ObjectGroups.dispatch(compute, draws.listCount * inList)
    }
  }

  override def close(): Unit = program.close()
}


private[scene] object BlendedPass {
  val shader: GlslPiece = new GlslPiece("blended", ArraySeq(GpuStruct[BlendedPush]),
    s"""// gives: void main()
       |// takes: chosen_version, drawn_object, object_groups
       |layout(push_constant) uniform Push { BlendedPush push; };
       |
       |void main() {
       |  int i = objectNumber();
       |  if (i >= push.lists * push.inList) return;
       |  int list = i / push.inList;
       |  int object = objectOf(push.drawn.at[i]);
       |  int place = object % ${ObjectGroups.size};
       |  int seen = push.seen.at[2 * (object / ${ObjectGroups.size} * push.allLists + list) + (place >> 5)];
       |  LodVersion version = push.versions.at[versionOf(shownWith(push.chosen.at[object], push.samples))];
       |  push.commands.at[i] = DrawIndexed(version.indexCount, seen >> (place & 31) & 1, version.firstIndex, version.vertexOffset, i);
       |}
       |""".stripMargin, ObjectGroups.glsl, ChosenVersion.glsl, DrawnObject.glsl)
}
