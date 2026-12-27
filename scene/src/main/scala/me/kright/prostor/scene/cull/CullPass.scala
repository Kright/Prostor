package me.kright.prostor.scene.cull

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.GpuPlaces.*
import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.{computeProgram, CullView, MaterialCoverage, SceneDraws}
import me.kright.prostor.scene.gpu.ObjectBounds
import me.kright.prostor.vulkan.struct.GpuStruct
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** Finds what each list sees, and how many commands each 64 objects need for it. */
private[scene] final class CullPass(compiler: ShaderCompiler)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val program = scope.addOrCloseScope(compiler.computeProgram("scene/cull", CullPass.shader))
  private val ofShown = scope.addOrCloseScope(compiler.computeProgram("scene/cull_shown", CullPass.ofShown))
  private val ofUncovered = scope.addOrCloseScope(compiler.computeProgram("scene/cull_uncovered", CullPass.ofUncovered))

  def record(list: VulkanCommandList, draws: SceneDraws, views: ArraySeq[CullView]): Unit = {
    record(list, draws, "cull") { compute =>
      compute.bind(program)
      compute.push(pushOf(list, draws, views))
    }
  }

  /** The second half of the lists gets what a view sees of what its last frame has shown, the first half nothing. */
  def recordShown(list: VulkanCommandList, draws: SceneDraws, views: ArraySeq[CullView], cover: DisplayCover): Unit = {
    record(list, draws, "cull_shown") { compute =>
      compute.bind(ofShown)
      compute.push(CullShownPush(pushOf(list, draws, views), cover.shown.buffer.address, cover.groupCount, displays = draws.listCount))
    }
  }

  /** After [[recordShown]]: the first half gets what is not behind the depths of `cover`, the second what of that it lacked. */
  def recordUncovered(list: VulkanCommandList, draws: SceneDraws, views: ArraySeq[CullView], cover: DisplayCover): Unit = {
    val seen = draws.selection
    record(list, draws, "cull_uncovered") { compute =>
      val eyes = PyramidView.of(draws.groups, seen.viewpoint.origin)
      compute.bind(ofUncovered)
      compute.push(CullUncoveredPush(
        cull = pushOf(list, draws, views),
        views = list.write(eyes.length)(i => eyes(i)),
        coverage = seen.writeCoverage(list),
        pyramid = cover.pyramid.image.whole.textureArray,
        displays = draws.listCount))
    }
  }

  override def close(): Unit = scope.close()

  private inline def record(list: VulkanCommandList, draws: SceneDraws, label: String)(inline pushed: VulkanComputeCommands => Unit): Unit = {
    val seen = draws.selection
    list.reads(seen.buffers.bounds).reads(seen.chosen.buffer).writes(draws.seen.buffer).writes(draws.starts.buffer).compute(label) { compute =>
      pushed(compute)
      ObjectGroups.dispatch(compute, seen.objectCount)
    }
  }

  private inline def pushOf(list: VulkanCommandList, draws: SceneDraws, views: ArraySeq[CullView]): CullPush = CullPush(
    origin = draws.selection.viewpoint.origin.wholeMetres,
    objects = draws.selection.objectCount,
    bounds = draws.selection.buffers.bounds.address,
    chosen = draws.selection.chosen.buffer.address,
    views = list.write(views.length)(i => views(i)),
    seen = draws.seen.buffer.output,
    counts = draws.starts.buffer.output,
    viewCount = views.length,
    lists = draws.allLists,
    rows = draws.rowCount,
    samples = draws.samples,
    reach = list.write(draws.selection.bucketCount + 1)(bucket => draws.selection.reachOf(bucket)))
}


private[scene] object CullPass {
  private val everything: GlslPiece = new GlslPiece("cull_everything", ArraySeq(GpuStruct[CullPush]),
    """// gives: CullPush cull; bool isCovered(int view, int bucket, vec3 center, float radius); uint partsOf(int object, uint lists)
      |layout(push_constant) uniform Push { CullPush cull; };
      |bool isCovered(int view, int bucket, vec3 center, float radius) { return false; }
      |uint partsOf(int object, uint lists) { return lists; }
      |""".stripMargin)

  private val shownBefore: GlslPiece = new GlslPiece("cull_shown_before", ArraySeq(GpuStruct[CullShownPush]),
    s"""// gives: CullPush cull; bool isCovered(int view, int bucket, vec3 center, float radius); uint partsOf(int object, uint lists)
       |layout(push_constant) uniform Push { CullShownPush push; };
       |CullPush cull = push.cull;
       |bool isCovered(int view, int bucket, vec3 center, float radius) { return false; }
       |
       |uint partsOf(int object, uint lists) {
       |  int group = object / ${ObjectGroups.size};
       |  int place = object % ${ObjectGroups.size};
       |  if (group >= push.groups) return 0u;
       |  uint before = 0u;
       |  for (uint left = lists; left != 0u; left &= left - 1u) {
       |    int list = findLSB(left);
       |    before |= (uint(push.shown.at[2 * (group * cull.lists + list) + (place >> 5)]) >> (place & 31) & 1u) << list;
       |  }
       |  return before << push.displays;
       |}
       |""".stripMargin)

  private val uncovered: GlslPiece = new GlslPiece("cull_uncovered_now", ArraySeq(GpuStruct[CullUncoveredPush]),
    s"""// gives: CullPush cull; bool isCovered(int view, int bucket, vec3 center, float radius); uint partsOf(int object, uint lists)
       |// takes: pyramid_view
       |layout(push_constant) uniform Push { CullUncoveredPush push; };
       |CullPush cull = push.cull;
       |
       |// a marking is drawn nearer than it is, by what its slope says
       |bool isCovered(int view, int bucket, vec3 center, float radius) {
       |  return push.coverage.at[bucket] != ${MaterialCoverage.Marking.ordinal} && isBehind(push.views.at[view], push.pyramid, center, radius);
       |}
       |
       |uint partsOf(int object, uint lists) {
       |  int group = object / ${ObjectGroups.size};
       |  int place = object % ${ObjectGroups.size};
       |  uint drawn = 0u;
       |  for (uint left = lists; left != 0u; left &= left - 1u) {
       |    int list = findLSB(left);
       |    drawn |= (uint(cull.seen.at[2 * (group * cull.lists + push.displays + list) + (place >> 5)]) >> (place & 31) & 1u) << list;
       |  }
       |  return lists | (lists & ~drawn) << push.displays;
       |}
       |""".stripMargin, PyramidView.glsl)

  val shader: GlslPiece = shader("cull", everything)
  val ofShown: GlslPiece = shader("cull_shown", shownBefore)
  val ofUncovered: GlslPiece = shader("cull_uncovered", uncovered)

  /** @param parts which of the objects in a view go into which lists */
  private def shader(name: String, parts: GlslPiece): GlslPiece = new GlslPiece(name, ArraySeq.empty,
    s"""// gives: void main()
       |// takes: chosen_version, cull_parts, cull_view, object_bounds, object_groups, order_in_group, places
       |// 64 bits a list
       |shared uint seen[${2 * SceneDraws.mostLists}];
       |
       |uint listsThatSee(ObjectBounds bounds) {
       |  vec3 center = nearOrigin(bounds.metres, bounds.inside, cull.origin);
       |  int bucket = bucketOf(bounds);
       |  float radius = bounds.radius + cull.reach.at[bucket];
       |  uint lists = 0u;
       |  for (int i = 0; i < cull.viewCount; i++) {
       |    CullView view = cull.views.at[i];
       |    if ((viewKindsOf(bounds) & view.kind) != 0 && mayShow(view, center, radius) && !isCovered(i, bucket, center, radius)) lists |= 1u << view.list;
       |  }
       |  return lists;
       |}
       |
       |void main() {
       |  int groups = groupsFor(cull.objects);
       |  int group = groupNumber();
       |  if (group >= groups) return;
       |  int i = objectNumber();
       |  int place = placeInGroup();
       |  if (place < 2 * cull.lists) seen[place] = 0u;
       |  // atomics, for others of the group add to them after the barrier, and a plain store need not be seen by then
       |  for (int row = place; row < cull.lists * cull.rows; row += ${ObjectGroups.size}) atomicExchange(cull.counts.at[row * groups + group], 0);
       |  int chain = 0;
       |  ChosenVersion shown = chosenVersion(0, 0);
       |  uint lists = 0u;
       |  if (i < cull.objects) {
       |    ObjectBounds bounds = cull.bounds.at[i];
       |    chain = bounds.chain;
       |    shown = shownWith(cull.chosen.at[i], cull.samples);
       |    if (versionOf(shown) != 0) lists = partsOf(i, listsThatSee(bounds));
       |  }
       |  shareKey(chain, shown);
       |
       |  for (uint left = lists; left != 0u; left &= left - 1u) atomicOr(seen[2 * findLSB(left) + (place >> 5)], 1u << (place & 31));
       |  memoryBarrierBuffer();
       |  barrier();
       |  if (place < 2 * cull.lists) cull.seen.at[2 * group * cull.lists + place] = int(seen[place]);
       |  if (lists == 0u) return;
       |
       |${GroupOrder.counting("cull")}
       |}
       |""".stripMargin, parts, GroupOrder.glsl, CullView.glsl, ViewGlsl.places)
}
