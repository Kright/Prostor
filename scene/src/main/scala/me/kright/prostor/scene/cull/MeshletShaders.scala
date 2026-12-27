package me.kright.prostor.scene.cull

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.{CullView, SceneDraws}
import me.kright.prostor.scene.gpu.ObjectBounds
import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** The shaders of [[MeshletPasses]]. */
private[scene] object MeshletShaders {
  /** how many batches the objects that some list sees want, for each bucket and 64 objects */
  val count: GlslPiece = new GlslPiece("meshlets_count", ArraySeq.empty,
    s"""// gives: void main()
       |// takes: chosen_version, meshlet_frame, meshlet_frame_pushed, object_bounds, object_groups
       |void main() {
       |  int groups = groupsFor(frame.objects);
       |  int group = groupNumber();
       |  if (group >= groups) return;
       |  int i = objectNumber();
       |  for (int row = placeInGroup(); row < frame.bucketCount; row += ${ObjectGroups.size}) atomicExchange(frame.starts.at[row * groups + group], 0);
       |  memoryBarrierBuffer();
       |  barrier();
       |  if (i >= frame.objects || !isSeenBySome(frame, i)) return;
       |  int bucket = bucketOf(frame.bounds.at[i]);
       |  int wanted = batchesWanted(frame, bucket, shownWith(frame.chosen.at[i], frame.samples));
       |  if (wanted > 0) atomicAdd(frame.starts.at[(bucket - 1) * groups + group], wanted);
       |}
       |""".stripMargin, MeshletFrame.pushed, ObjectGroups.glsl, ObjectBounds.glsl)

  /** the batches of the objects that find room, and the commands of those that do not or are drawn whole anyway */
  val batches: GlslPiece = new GlslPiece("meshlets_batches", ArraySeq.empty,
    s"""// gives: void main()
       |// takes: chosen_version, drawn_object, meshlet_frame, meshlet_frame_pushed, object_groups, order_in_group
       |// 64 bits a list
       |shared uint seen[${2 * SceneDraws.mostLists}];
       |shared int wanted[${ObjectGroups.size}];
       |
       |void main() {
       |  int groups = groupsFor(frame.objects);
       |  int group = groupNumber();
       |  if (group >= groups) return;
       |  int i = objectNumber();
       |  int place = placeInGroup();
       |  if (place < 2 * frame.lists) seen[place] = uint(frame.seen.at[2 * group * frame.lists + place]);
       |  for (int row = place; row < frame.lists * frame.rows; row += ${ObjectGroups.size}) atomicExchange(frame.counts.at[row * groups + group], 0);
       |  int chain = 0;
       |  ChosenVersion shown = chosenVersion(0, 0);
       |  if (i < frame.objects) {
       |    chain = frame.bounds.at[i].chain;
       |    shown = shownWith(frame.chosen.at[i], frame.samples);
       |  }
       |  shareKey(chain, shown);
       |
       |  uint lists = 0u;
       |  for (int list = 0; list < frame.lists; list++) lists |= (seen[2 * list + (place >> 5)] >> (place & 31) & 1u) << list;
       |  int bucket = ${ObjectBounds.bucket.glsl("chain")};
       |  int own = lists == 0u ? 0 : batchesWanted(frame, bucket, shown);
       |  wanted[place] = own;
       |  barrier();
       |
       |  if (own > 0) {
       |    int first = frame.starts.at[(bucket - 1) * groups + group];
       |    // those of its bucket: nothing in the middle of a switch wants any
       |    for (int k = 0; k < place; k++) if (rowOf(k) == rowOf(place)) first += wanted[k];
       |    if (first + own <= frame.buckets.at[bucket].room) {
       |      first += frame.buckets.at[bucket].first;
       |      for (int k = 0; k < own; k++) frame.batches.at[first + k] = MeshletBatch(i, versionOf(shown), first);
       |      frame.drawn.at[frame.places + first] = drawnObject(i, 0);
       |      frame.firsts.at[i] = first;
       |      for (uint left = lists; left != 0u; left &= left - 1u) atomicAnd(seen[2 * findLSB(left) + (place >> 5)], ~(1u << (place & 31)));
       |      lists = 0u;
       |    } else own = 0;
       |  }
       |  if (own == 0 && i < frame.objects) frame.firsts.at[i] = -1;
       |  memoryBarrierBuffer();
       |  barrier();
       |
       |${GroupOrder.counting("frame")}
       |}
       |""".stripMargin, MeshletFrame.pushed, GroupOrder.glsl, DrawnObject.glsl)

  private val anywhere: GlslPiece = new GlslPiece("meshlets_anywhere", ArraySeq.empty,
    """// gives: MeshletFrame frame; bool isCovered(PyramidView eye, vec3 center, float radius)
      |layout(push_constant) uniform Push { MeshletPush push; };
      |MeshletFrame frame = push.frame.at[0];
      |bool isCovered(PyramidView eye, vec3 center, float radius) { return false; }
      |""".stripMargin, MeshletFrame.glsl, PyramidView.glsl)

  private val uncovered: GlslPiece = new GlslPiece("meshlets_uncovered", ArraySeq(GpuStruct[MeshletUncoveredPush]),
    """// gives: MeshletFrame frame; bool isCovered(PyramidView eye, vec3 center, float radius)
      |// takes: pyramid_view
      |layout(push_constant) uniform Push { MeshletUncoveredPush push; };
      |MeshletFrame frame = push.frame.at[0];
      |bool isCovered(PyramidView eye, vec3 center, float radius) { return isBehind(eye, push.pyramid, center, radius); }
      |""".stripMargin, MeshletFrame.glsl, PyramidView.glsl)

  val cull: GlslPiece = cull("meshlets_cull", anywhere)
  val cullUncovered: GlslPiece = cull("meshlets_cull_uncovered", uncovered)

  /** which pieces of a batch each list sees
   *
   * @param cover what is behind other things */
  private def cull(name: String, cover: GlslPiece): GlslPiece = new GlslPiece(name, ArraySeq.empty,
    s"""// gives: void main()
       |// takes: cull_view, meshlet_runs, meshlet_stream, ${cover.name}, object_bounds, object_groups, places
       |struct Cone { vec3 axis; float cutoff; float narrowest; };
       |
       |shared uint found[${ObjectGroups.size}];
       |shared int leftMeshlets[${ObjectGroups.size / 2}];
       |shared int leftTriangles[${ObjectGroups.size / 2}];
       |
       |// Never true for a piece that a pixel sees something of. A triangle that is seen from behind may still be drawn, if the grid that its corners are moved to turns it over:
       |// it is narrower there than a step or so. So a piece is turned away by an angle more than its cone tells, the larger the narrower its triangles are for a pixel.
       |//
       |// `lost` of the place of a vertex
       |bool isTurnedAway(PyramidView eye, vec3 to, float radius, Cone cone, float lost) {
       |  float away = length(to);
       |  float ahead = dot(eye.ahead, to);
       |  // what a plane cuts has corners of its own
       |  if (cone.cutoff >= 1.0 || ahead - radius <= eye.near || eye.near <= eye.far * (ahead + radius)) return false;
       |  float flatBelow = (frame.snap * (away + radius) / min(eye.perX, eye.perY) + 2.0 * lost) / max(cone.narrowest, 1e-20);
       |  return dot(to, cone.axis) >= (cone.cutoff + flatBelow) * away + radius;
       |}
       |
       |// reach: how far from zero its mesh begins; floats lose a part of it
       |uint listsThatSee(vec3 center, float radius, Cone cone, float reach, uint lists) {
       |  uint seen = 0u;
       |  for (int i = 0; i < frame.viewCount; i++) {
       |    CullView view = frame.views.at[i];
       |    uint own = (1u << view.list | 1u << (view.list + frame.depthShift)) & lists;
       |    if ((own & ~seen) == 0u) continue;
       |    PyramidView eye = frame.eyes.at[i];
       |    vec3 to = center - eye.eye;
       |    float lost = 1e-6 * (length(to) + radius + reach);
       |    float sure = radius + 4.0 * lost;
       |    if (!mayShow(view, center, sure) || isTurnedAway(eye, to, sure, cone, lost) || isCovered(eye, center, sure)) continue;
       |    seen |= own;
       |  }
       |  return seen;
       |}
       |
       |void main() {
       |  int batch = groupNumber();
       |  int place = placeInGroup();
       |  if (batch > frame.room) return;
       |  MeshletBatch own = frame.batches.at[batch];
       |  if (own.version == 0) {
       |    if (place < frame.lists) frame.runs.at[place * (frame.room + 1) + batch] = 0;
       |    return;
       |  }
       |  found[place] = 0u;
       |  if (place < ${ObjectGroups.size / 2}) {
       |    leftMeshlets[place] = 0;
       |    leftTriangles[place] = 0;
       |  }
       |  barrier();
       |
       |  VersionMeshlets of = frame.meshlets.at[own.version];
       |  int number = (batch - own.first) * ${MeshletBatch.size} + place;
       |  int group = own.slot / ${ObjectGroups.size};
       |  int bucket = bucketOf(frame.bounds.at[own.slot]);
       |  if (number < of.count) {
       |    uint lists = 0u;
       |    int word = own.slot % ${ObjectGroups.size} >> 5;
       |    for (int list = 0; list < frame.lists; list++) {
       |      lists |= (uint(frame.seen.at[2 * (group * frame.lists + list) + word]) >> (own.slot & 31) & 1u) << list;
       |    }
       |    Meshlet piece = meshletAt(frame, of, number);
       |    ObjectPlace stand = frame.stands.at[own.slot];
       |    vec3 center = nearOrigin(stand.metres, stand.inside + turned(stand.rotor, stand.scale * piece.center), frame.origin);
       |    // a material of two sides has fronts everywhere
       |    float cutoff = frame.buckets.at[bucket].hasCone != 0 ? piece.cone.w : 1.0;
       |    Cone cone = Cone(turned(stand.rotor, piece.cone.xyz), cutoff, stand.scale * piece.narrowest);
       |    uint shown = listsThatSee(center, stand.scale * piece.radius, cone, stand.scale * length(piece.center), lists);
       |    for (uint left = shown; left != 0u; left &= left - 1u) atomicOr(found[2 * findLSB(left) + (place >> 5)], 1u << (place & 31));
       |    if (frame.isCounted != 0) {
       |      for (uint left = lists & ~shown; left != 0u; left &= left - 1u) {
       |        atomicAdd(leftMeshlets[findLSB(left)], 1);
       |        atomicAdd(leftTriangles[findLSB(left)], piece.indexCount / 3);
       |      }
       |    }
       |  }
       |  barrier();
       |
       |  if (place >= frame.lists) return;
       |  uvec2 bits = uvec2(found[2 * place], found[2 * place + 1]);
       |  uvec2 starts = runStarts(bits);
       |  int runs = bitCount(starts.x) + bitCount(starts.y);
       |  int at = batch * frame.lists + place;
       |  frame.bits.at[2 * at] = int(bits.x);
       |  frame.bits.at[2 * at + 1] = int(bits.y);
       |  int inRuns = place * (frame.room + 1) + batch;
       |  frame.runs.at[inRuns] = runs;
       |  // plain things have the first row of a bucket; sums do not hang on the order
       |  if (runs > 0) atomicAdd(frame.counts.at[(place * frame.rows + 2 * (bucket - 1)) * groupsFor(frame.objects) + group], runs);
       |  if (frame.isCounted != 0) frame.leftOut.at[inRuns] = MeshletsLeftOut(leftMeshlets[place], leftTriangles[place]);
       |}
       |""".stripMargin, cover, MeshletFrame.stream, runs, ObjectGroups.glsl, ObjectBounds.glsl, CullView.glsl, PyramidView.glsl, ViewGlsl.places)

  /** the commands of the runs of a batch */
  val commands: GlslPiece = new GlslPiece("meshlets_commands", ArraySeq.empty,
    s"""// gives: void main()
       |// takes: meshlet_frame, meshlet_frame_pushed, meshlet_runs, meshlet_stream, object_groups
       |void main() {
       |  int batch = groupNumber();
       |  if (batch >= frame.room) return;
       |  MeshletBatch own = frame.batches.at[batch];
       |  if (own.version == 0) return;
       |  int place = placeInGroup();
       |  int first = (batch - own.first) * ${MeshletBatch.size};
       |  VersionMeshlets of = frame.meshlets.at[own.version];
       |  if (first + place >= of.count) return;
       |
       |  for (int list = 0; list < frame.lists; list++) {
       |    int at = 2 * (batch * frame.lists + list);
       |    uvec2 bits = uvec2(frame.bits.at[at], frame.bits.at[at + 1]);
       |    uvec2 starts = runStarts(bits);
       |    if (!isIn(starts, place)) continue;
       |    int last = place;
       |    while (last + 1 < ${MeshletBatch.size} && isIn(bits, last + 1)) last++;
       |    uvec2 before = place < 32 ? uvec2((1u << place) - 1u, 0u) : uvec2(~0u, (1u << (place - 32)) - 1u);
       |    int command = frame.gaps.at[list * (frame.room + 1) + own.first] + runsBefore(frame, list, batch) + bitCount(starts.x & before.x) + bitCount(starts.y & before.y);
       |
       |    LodVersion version = frame.versions.at[own.version];
       |    Meshlet begin = meshletAt(frame, of, first + place);
       |    Meshlet end = meshletAt(frame, of, first + last);
       |    int firstOfVersion = meshletAt(frame, of, 0).firstIndex;
       |    frame.commands.at[command] = DrawIndexed(end.firstIndex + end.indexCount - begin.firstIndex, 1,
       |      version.firstIndex + begin.firstIndex - firstOfVersion, version.vertexOffset, frame.places + own.first);
       |  }
       |}
       |""".stripMargin, MeshletFrame.pushed, MeshletFrame.stream, runs, ObjectGroups.glsl)

  private lazy val runs: GlslPiece = new GlslPiece("meshlet_runs", ArraySeq.empty,
    s"""// gives: bool isIn(uvec2 places, int place); uvec2 runStarts(uvec2 bits)
      |${ObjectGroups.isIn}
      |// those whose neighbour before them is not in `bits`
      |uvec2 runStarts(uvec2 bits) { return bits & ~uvec2(bits.x << 1, bits.y << 1 | bits.x >> 31); }
      |""".stripMargin)
}
