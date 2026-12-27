package me.kright.prostor.scene.cull

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.{computeProgram, SceneDraws, SceneSelection}
import me.kright.prostor.vulkan.struct.{GpuOutput, GpuStruct}
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanCommandList, VulkanComputeCommands, VulkanDevice}

import scala.collection.immutable.ArraySeq

/** Finds where the commands of each 64 objects begin, and how many a row has: the sums of the counts before them, a group of the shader a
 * row. */
private[scene] final class StartsPass(compiler: ShaderCompiler)(using VulkanDevice) extends AutoCloseable {
  private val program = compiler.computeProgram("scene/starts", StartsPass.shader)

  def record(list: VulkanCommandList, seen: SceneSelection, draws: SceneDraws): Unit = {
    val starts = draws.starts.buffer
    val lengths = draws.lengths.buffer
    list.writes(starts).writes(lengths).compute("starts") { compute =>
      sum(compute, starts.output, lengths.output, draws.allLists * draws.rowCount, ObjectGroups.countFor(seen.objectCount))
    }
  }

  /** The numbers of `starts` in each row become the sums of those before them.
   *
   * @param lengths the sum of each row */
  def sum(compute: VulkanComputeCommands, starts: GpuOutput[Int], lengths: GpuOutput[Int], rows: Int, groups: Int): Unit = {
    compute.bind(program)
    compute.push(StartsPush(starts, lengths, groups))
    compute.dispatch(rows, 1, 1)
  }

  override def close(): Unit = program.close()
}


private[scene] object StartsPass {
  private inline val width = 256

  val shader: GlslPiece = new GlslPiece("starts", ArraySeq(GpuStruct[StartsPush]),
    s"""// gives: void main()
       |layout(local_size_x = $width) in;
       |layout(push_constant) uniform Push { StartsPush push; };
       |shared int sums[$width];
       |
       |void main() {
       |  int row = int(gl_WorkGroupID.x);
       |  int place = int(gl_LocalInvocationIndex);
       |  int before = 0;
       |  for (int first = 0; first < push.groups; first += $width) {
       |    int group = first + place;
       |    int at = row * push.groups + group;
       |    int own = group < push.groups ? push.starts.at[at] : 0;
       |    sums[place] = own;
       |    barrier();
       |    // each round joins blocks: of a block of 2 * step the second half gets the sum of the first
       |    for (int step = 1; step < $width; step *= 2) {
       |      if ((place & step) != 0) sums[place] += sums[(place & ~(2 * step - 1)) + step - 1];
       |      barrier();
       |    }
       |    if (group < push.groups) push.starts.at[at] = before + sums[place] - own;
       |    before += sums[${width - 1}];
       |    barrier();
       |  }
       |  if (place == 0) push.lengths.at[row] = before;
       |}
       |""".stripMargin)
}
