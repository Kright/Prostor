package me.kright.prostor.scene

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.GpuPlaces.*
import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.caster.{ShadowCullPush, ShadowView}
import me.kright.prostor.scene.cull.{ChosenVersion, DrawnObject, GroupOrder, ObjectGroups}
import me.kright.prostor.scene.gpu.{ListOwnedPool, ObjectBounds, ObjectExtra}
import me.kright.prostor.vulkan.struct.GpuStruct
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanCommandList, VulkanDevice}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Finds on the GPU which things are seen in which maps of shadows, in the versions that `select` has chosen, in one pass over all of them.
 * One thread at a time.
 *
 * Its lists have room for every object of the scene in every map as long as that is not too much; then for what is expected.
 * What did not fit is told, and there is more room then.
 *
 * @param mostObjects  room for all is no more than this: 16 MB a list
 * @param mostCommands the same of commands: 20 MB a list, for seven maps of the sun with 150 000 objects */
final class ShadowCuller(compiler: ShaderCompiler, mostObjects: Int = 1 << 22, mostCommands: Int = 1 << 20)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val all = scope.addOrCloseScope(new ListOwnedPool(() => new ShadowDraws))
  private val program = scope.addOrCloseScope(compiler.computeProgram("shadows/cull", ShadowCuller.shader))
  private val untold = new java.util.ArrayDeque[ShadowDraws]()
  private var known = 0
  /** of the last [[cull]] */
  private var room = 0
  /** of the last draws that were begun */
  private var last: ShadowDraws | Null = null
  private var listCount = 0
  private var countedList = 0
  private val counted = ArrayBuffer[ShadowMapCounts]()

  /** whether [[counts]] are kept: from the next [[cull]] on what it writes is read back by the CPU. Without it nothing is */
  var isCounting: Boolean = false

  /** what the last list has drawn that had any maps to draw and is done by now, map by map */
  def counts: ArraySeq[ShadowMapCounts] = counted.to(ArraySeq)

  /** for objects in all maps of one [[ShadowDraws]] */
  def objectRoom: Int = Math.max(room, known)

  /** Tells the owners of maps what has come of earlier lists, and begins new ones. Several in a list are possible.
   *
   * Of the last list nothing is told, though it may be known: with two frames in flight that is so or not by the clock, and maps, their room and the
   * memory would be other ones from run to run.
   *
   * @param seen of `list` */
  def begin(list: VulkanCommandList, seen: SceneSelection): ShadowDraws = {
    // before `take`, which may give the last one again
    if (last == null || !last.nn.isOf(list)) listCount += 1
    tellBefore(listCount - 1)
    val draws = all.take(list)
    draws.begin(seen, listCount)
    last = draws
    untold.add(draws)
    draws
  }

  /** all that is known by now; for one that begins nothing in this frame */
  def tell(): Unit = tellBefore(Int.MaxValue)

  /** @param number of a list; what was given up is told at once */
  private def tellBefore(number: Int): Unit = {
    while (!untold.isEmpty && isTold(untold.getFirst.nn, number)) {
      val draws = untold.removeFirst.nn
      if (draws.isCounted) {
        if (draws.listNumber != countedList) counted.clear()
        countedList = draws.listNumber
        draws.addCounts(counted)
      }
      val needed = draws.tell()
      if (needed > known) known = Math.min(needed + needed / 4, 1 << DrawnObject.placeBits)
    }
  }

  private def isTold(draws: ShadowDraws, number: Int): Boolean = draws.isDecided && (draws.listNumber < number || draws.isGivenUp)

  /** once for each `draws`, when it has all its maps */
  def cull(list: VulkanCommandList, draws: ShadowDraws): Unit = {
    if (!draws.isOf(list)) throw new IllegalStateException(s"the list \"${list.label}\" culls maps of another list, or of one that is submitted or given up")
    room = Math.max(known, Math.min(draws.size.toLong * draws.selection.objectRoom, mostObjects).toInt)
    if (!draws.layOut(room, mostCommands)) return

    val seen = draws.selection
    val buffers = seen.buffers
    val chosen = seen.chosen.buffer
    val counts = draws.counts.buffer
    val commands = draws.commands.buffer
    val drawn = draws.drawn.buffer
    draws.clear(list)
    list.reads(buffers.bounds).reads(buffers.extras).reads(buffers.versions).reads(chosen).writes(counts).writes(commands).writes(drawn).compute("cull shadows") { compute =>
      compute.bind(program)
      compute.push(ShadowCullPush(
        origin = seen.viewpoint.origin.wholeMetres,
        objects = seen.objectCount,
        bounds = buffers.bounds.address,
        chosen = chosen.address,
        extras = buffers.extras.address,
        versions = buffers.versions.address,
        views = draws.writeViews(list),
        rowOf = list.write(seen.bucketCount + 1)(bucket => draws.rowOfBucket(bucket)),
        reach = list.write(seen.bucketCount + 1)(bucket => seen.reachOf(bucket)),
        firsts = list.write(draws.size * draws.rowCount + 1)(row => draws.firstCommands(row)),
        counts = counts.output,
        commands = commands.output,
        drawn = drawn.output,
        viewCount = draws.size,
        rows = draws.rowCount,
        room = room))
      ObjectGroups.dispatch(compute, seen.objectCount)
    }
    draws.readCounts(list, isCounting)
  }

  override def close(): Unit = scope.close()
}


object ShadowCuller {
  /** Each 64 neighbours find what they need of the lists and take it by atomics, so the order of commands and objects is not the same each
   * time; in a depth it is not seen. */
  private[scene] val shader: GlslPiece = new GlslPiece("cull_shadows", ArraySeq(GpuStruct[ShadowCullPush]),
    s"""// gives: void main()
       |// takes: chosen_version, drawn_object, object_bounds, object_groups, order_in_group, places, shadow_view
       |layout(push_constant) uniform Push { ShadowCullPush push; };
       |
       |// by view
       |shared uint seen[${2 * ShadowDraws.mostViews}];
       |// bits of views that see any of the 64
       |shared uint seeing[${ShadowDraws.mostViews / 32}];
       |shared int firstDrawn[${ShadowDraws.mostViews}];
       |
       |int countOf(uvec2 places) { return bitCount(places.x) + bitCount(places.y); }
       |
       |uvec2 seenIn(int view) { return uvec2(seen[2 * view], seen[2 * view + 1]); }
       |
       |void find(int i, int place, ObjectBounds bounds) {
       |  vec3 center = nearOrigin(bounds.metres, bounds.inside, push.origin);
       |  float radius = bounds.radius + push.reach.at[bucketOf(bounds)];
       |  int kinds = viewKindsOf(bounds);
       |  for (int v = 0; v < push.viewCount; v++) {
       |    ShadowView view = push.views.at[v];
       |    if ((kinds & view.kind) == 0 || !mayCast(view, center, radius)) continue;
       |    ObjectExtra extra = push.extras.at[i];
       |    if (extra.group != view.except && (view.lensesCast != 0 || extra.lens < 0)) {
       |      atomicOr(seen[2 * v + (place >> 5)], 1u << (place & 31));
       |      atomicOr(seeing[v >> 5], 1u << (v & 31));
       |    }
       |  }
       |}
       |
       |void main() {
       |  if (groupNumber() >= groupsFor(push.objects)) return;
       |  int i = objectNumber();
       |  int place = placeInGroup();
       |  for (int word = place; word < 2 * push.viewCount; word += ${ObjectGroups.size}) seen[word] = 0u;
       |  if (place < seeing.length()) seeing[place] = 0u;
       |  bool isThere = i < push.objects;
       |  ObjectBounds bounds = push.bounds.at[isThere ? i : 0];
       |  ChosenVersion shown = isThere ? shownWith(push.chosen.at[i], 1) : chosenVersion(0, 0);
       |  int row = versionOf(shown) != 0 ? push.rowOf.at[bucketOf(bounds)] : -1;
       |  barrier();
       |  if (row >= 0) find(i, place, bounds);
       |  barrier();
       |  uint all = 0u;
       |  for (int word = 0; word < seeing.length(); word++) all |= seeing[word];
       |  if (all == 0u) return;
       |
       |  shareKey(isThere ? bounds.chain : 0, shown);
       |  for (int v = place; v < push.viewCount; v += ${ObjectGroups.size}) {
       |    int objects = countOf(seenIn(v));
       |    firstDrawn[v] = objects == 0 ? 0 : atomicAdd(push.counts.at[push.viewCount * (push.rows + 1)], objects);
       |  }
       |  barrier();
       |  if (row < 0) return;
       |
       |  // among the 64: those drawn by commands before, by the same command, and of these the earlier ones
       |  uvec2 before = uvec2(0u), together = uvec2(0u), earlier = uvec2(0u);
       |  for (int k = 0; k < ${ObjectGroups.size}; k++) {
       |    uint bit = 1u << (k & 31);
       |    if (keys[k] < keys[place]) before[k >> 5] |= bit;
       |    if (keys[k] == keys[place]) {
       |      together[k >> 5] |= bit;
       |      if (k < place) earlier[k >> 5] |= bit;
       |    }
       |  }
       |  LodVersion version = push.versions.at[versionOf(shown)];
       |  for (int word = 0; word < seeing.length(); word++) for (uint left = seeing[word]; left != 0u; left &= left - 1u) {
       |    int v = 32 * word + findLSB(left);
       |    uvec2 places = seenIn(v);
       |    if (!isIn(places, place)) continue;
       |    int at = firstDrawn[v] + countOf(places & before) + countOf(places & earlier);
       |    bool hasRoom = firstDrawn[v] + countOf(places) <= push.room;
       |    if (hasRoom) push.drawn.at[at] = drawnObject(i, 0);
       |    if (countOf(places & earlier) > 0) continue;
       |
       |    int of = v * push.rows + row;
       |    int command = push.firsts.at[of] + atomicAdd(push.counts.at[of], 1);
       |    if (!hasRoom) atomicAdd(push.counts.at[push.viewCount * push.rows + v], 1);
       |    if (command < push.firsts.at[of + 1]) {
       |      int instances = hasRoom ? countOf(places & together) : 0;
       |      push.commands.at[command] = DrawIndexed(version.indexCount, instances, version.firstIndex, version.vertexOffset, at);
       |    }
       |  }
       |}
       |""".stripMargin, GroupOrder.glsl, ShadowView.glsl, DrawnObject.glsl, ViewGlsl.places)
}
