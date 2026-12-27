package me.kright.prostor.scene.cull

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.{computeProgram, LodVersion, SceneDraws}
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanCommandList, VulkanComputeCommands, VulkanDevice}

import scala.collection.immutable.ArraySeq

/** Writes the lists: the objects seen among each 64, by their versions, and a command for each version.
 *
 * @param hasMeshlets it leaves gaps for the commands of objects that go by pieces, and writes where they are */
private[scene] final class CommandsPass(compiler: ShaderCompiler, hasMeshlets: Boolean = false)(using VulkanDevice) extends AutoCloseable {
  private val program =
    if (hasMeshlets) compiler.computeProgram("scene/meshlets/gaps", CommandsPass.withMeshlets) else compiler.computeProgram("scene/commands", CommandsPass.shader)

  def record(list: VulkanCommandList, draws: SceneDraws): Unit = record(list, draws, (compute, push) => compute.push(push))

  /** for a pass that has meshlets */
  def record(list: VulkanCommandList, draws: SceneDraws, frame: GpuAddress[MeshletFrame]): Unit =
    record(list, draws, (compute, push) => compute.push(CommandsMeshletsPush(push, frame)))

  /** `push` is given a constructor call and not a value of it, for a struct is written by such a call without an object */
  private inline def record(list: VulkanCommandList, draws: SceneDraws, inline push: (VulkanComputeCommands, CommandsPush) => Unit): Unit = {
    val seen = draws.selection
    val bounds = seen.buffers.bounds
    val versions = seen.buffers.versions
    val chosen = seen.chosen.buffer
    val bits = draws.seen.buffer
    val starts = draws.starts.buffer
    val drawn = draws.drawn.buffer
    val commands = draws.commands.buffer
    list.reads(bounds).reads(versions).reads(chosen).reads(bits).reads(starts).writes(drawn).writes(commands).compute("commands") { compute =>
      compute.bind(program)
      push(compute, CommandsPush(
        bounds = bounds.address,
        chosen = chosen.address,
        versions = versions.address,
        seen = bits.address,
        starts = starts.address,
        rowFirst = list.write(draws.rowCount)(row => draws.firstOfRow(row)),
        drawn = drawn.output,
        commands = commands.output,
        objects = seen.objectCount,
        lists = draws.allLists,
        rows = draws.rowCount,
        room = draws.roomOfList,
        samples = draws.samples))
      ObjectGroups.dispatch(compute, seen.objectCount, times = draws.allLists)
    }
  }

  override def close(): Unit = program.close()
}


private[scene] object CommandsPass {
  private lazy val besideMeshlets: GlslPiece = new GlslPiece("commands_beside_meshlets", ArraySeq(GpuStruct[CommandsMeshletsPush]),
    """// gives: CommandsPush push; bool isWhole(int object); int runsOf(int object, int list); void keepGap(int object, int list, int command)
      |// takes: chosen_version, meshlet_frame
      |layout(push_constant) uniform Push { CommandsMeshletsPush pushed; };
      |CommandsPush push = pushed.commands;
      |MeshletFrame frame = pushed.frame.at[0];
      |bool isWhole(int object) { return frame.firsts.at[object] < 0; }
      |
      |// of an object that is not whole
      |int runsOf(int object, int list) {
      |  int first = frame.firsts.at[object];
      |  return runsBefore(frame, list, first + batchCountOf(frame, versionOf(shownWith(frame.chosen.at[object], frame.samples)))) - runsBefore(frame, list, first);
      |}
      |
      |void keepGap(int object, int list, int command) {
      |  int first = frame.firsts.at[object];
      |  frame.gaps.at[list * (frame.room + 1) + first] = command - runsBefore(frame, list, first);
      |}
      |""".stripMargin, MeshletFrame.glsl)

  /** up to `isSeen` */
  private val beginning =
    s"""// it is the first one of its command
       |shared bool isLeading[${ObjectGroups.size}];
       |
       |void main() {
       |  int groups = groupsFor(push.objects);
       |  int group = groupNumber();
       |  int list = int(gl_WorkGroupID.z);
       |  if (group >= groups) return;
       |  int bits = 2 * (group * push.lists + list);
       |  uvec2 seen = uvec2(push.seen.at[bits], push.seen.at[bits + 1]);
       |  if (seen == uvec2(0u)) return;
       |
       |  int i = objectNumber();
       |  int place = placeInGroup();
       |  bool isThere = i < push.objects;
       |  ChosenVersion shown = isThere ? shownWith(push.chosen.at[i], push.samples) : chosenVersion(0, 0);
       |  shareKey(isThere ? push.bounds.at[i].chain : 0, shown);
       |
       |  bool isSeen = isIn(seen, place);""".stripMargin

  /** who is drawn by the same command, and who leads it
   *
   * @param isDrawn    whether this object goes by such a command
   * @param isDrawnToo the same of the object `k` */
  private def leading(isDrawn: String, isDrawnToo: String): String =
    s"""  int key = keys[place];
       |  int instances = 0;
       |  int before = 0;
       |  bool leads = $isDrawn;
       |  for (int k = 0; k < ${ObjectGroups.size}; k++) {
       |    if ($isDrawnToo) {
       |      if (keys[k] == key) {
       |        instances++;
       |        if (k < place) leads = false;
       |      }
       |      if (keys[k] < key || (keys[k] == key && k < place)) before++;
       |    }
       |  }
       |  isLeading[place] = leads;
       |  barrier();
       |  if (!isSeen) return;
       |""".stripMargin

  private val place =
    s"""  int at = (list * groups + group) * ${ObjectGroups.size} + before;
       |  push.drawn.at[at] = drawnObject(i, eighthsOf(shown));
       |  if (!leads) return;
       |""".stripMargin

  private val command =
    "  int command = list * push.room + push.rowFirst.at[row] + push.starts.at[(list * push.rows + row) * groups + group] + commandsBefore;"

  private val end =
    """  LodVersion version = push.versions.at[finerOf(shown)];
      |  push.commands.at[command] = DrawIndexed(version.indexCount, instances, version.firstIndex, version.vertexOffset, at);
      |  if (isSwitching(place)) {
      |    version = push.versions.at[nextOf(shown)];
      |    int coarser = instanceOfCoarser(at);
      |    push.commands.at[command + 1] = DrawIndexed(version.indexCount, instances, version.firstIndex, version.vertexOffset, coarser);
      |  }
      |}""".stripMargin

  /** It knows nothing of pieces: a scene without them pays nothing for them. */
  val shader: GlslPiece = new GlslPiece("commands", ArraySeq(GpuStruct[CommandsPush]),
    s"""// gives: void main()
       |// takes: chosen_version, drawn_object, object_groups, order_in_group
       |layout(push_constant) uniform Push { CommandsPush push; };
       |$beginning
       |${leading(isDrawn = "isSeen", isDrawnToo = "isIn(seen, k)")}
       |$place
       |  int row = rowOf(place);
       |  int commandsBefore = 0;
       |  for (int k = 0; k < ${ObjectGroups.size}; k++) if (isLeading[k] && keys[k] < key && rowOf(k) == row) commandsBefore += commandsOf(row);
       |$command
       |$end
       |""".stripMargin, GroupOrder.glsl, DrawnObject.glsl)

  /** lazy: a scene without pieces does not wait for its texts at the start */
  lazy val withMeshlets: GlslPiece = new GlslPiece("commands_gaps", ArraySeq.empty,
    s"""// gives: void main()
       |// takes: chosen_version, commands_beside_meshlets, drawn_object, object_groups, order_in_group
       |// commands of an object by itself, -1 if it is not seen or goes whole
       |shared int runs[${ObjectGroups.size}];
       |$beginning
       |  runs[place] = isSeen && !isWhole(i) ? runsOf(i, list) : -1;
       |  barrier();
       |${leading(isDrawn = "isSeen && runs[place] < 0", isDrawnToo = "isIn(seen, k) && runs[k] < 0")}
       |  int row = rowOf(place);
       |  // those of a key that go by pieces are before those that go whole: a room is filled in the order of slots
       |  int commandsBefore = 0;
       |  for (int k = 0; k < ${ObjectGroups.size}; k++) {
       |    if (rowOf(k) != row) continue;
       |    if (isLeading[k] && keys[k] < key) commandsBefore += commandsOf(row);
       |    if (runs[k] > 0 && (keys[k] < key || (keys[k] == key && (k < place || runs[place] < 0)))) commandsBefore += runs[k];
       |  }
       |$command
       |  if (runs[place] >= 0) {
       |    keepGap(i, list, command);
       |    return;
       |  }
       |
       |$place
       |$end
       |""".stripMargin, besideMeshlets, GroupOrder.glsl, DrawnObject.glsl)
}
