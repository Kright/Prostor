package me.kright.prostor.scene.cull

import me.kright.prostor.view.GpuPlaces.*
import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.{computeProgram, LodRule, MaterialCoverage, NodeLod, ReadyVersions, SceneSelection, ViewKind, given}
import me.kright.prostor.scene.gpu.{ObjectBounds, ObjectLod}
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuUntypedAddress}
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanCommandList, VulkanDevice, VulkanProgram}

import scala.collection.immutable.ArraySeq

/** Chooses a version for every object, those behind the viewer too. */
private[scene] final class VersionsPass(rule: LodRule[?], compiler: ShaderCompiler)(using VulkanDevice) extends AutoCloseable {
  private val program = compiler.computeProgram("scene/versions", VersionsPass.shader(rule))
  /** null until [[prepareReady]] */
  private var amongReady: VulkanProgram | Null = null

  /** before the first [[recordReady]] */
  def prepareReady(): Unit = if (amongReady == null) amongReady = compiler.computeProgram("scene/versions/ready", VersionsPass.amongReady(rule))

  def record(list: VulkanCommandList, seen: SceneSelection): Unit = {
    val own = writeOwn(list)
    list.reads(seen.buffers.bounds).reads(seen.buffers.versions).reads(seen.buffers.lods).writes(seen.chosen.buffer).compute("versions") { compute =>
      compute.bind(program)
      compute.push(pushOf(list, seen, own))
      ObjectGroups.dispatch(compute, seen.objectCount)
    }
  }

  /** @param frame what `ready` has said of `seen` */
  def recordReady(list: VulkanCommandList, seen: SceneSelection, ready: ReadyVersions, frame: GpuAddress[ReadyVersionsFrame]): Unit = {
    val own = writeOwn(list)
    list.reads(seen.buffers.bounds).reads(seen.buffers.versions).reads(seen.buffers.lods).reads(ready.made)
      .writes(ready.stamps).writes(ready.wanted).writes(seen.chosen.buffer).compute("versions") { compute =>
      compute.bind(amongReady.nn)
      compute.push(VersionsReadyPush(pushOf(list, seen, own), frame))
      ObjectGroups.dispatch(compute, seen.objectCount)
    }
  }

  override def close(): Unit = {
    program.close()
    val other = amongReady
    if (other != null) other.close()
  }

  private def writeOwn(list: VulkanCommandList): GpuUntypedAddress = GpuUntypedAddress(rule.write(list).bits)

  private inline def pushOf(list: VulkanCommandList, seen: SceneSelection, own: GpuUntypedAddress): VersionsPush = VersionsPush(
    origin = seen.viewpoint.origin.wholeMetres,
    objects = seen.objectCount,
    inside = seen.viewpoint.sizesFrom - seen.viewpoint.origin,
    pixelAngle = seen.viewpoint.sizeAngle.toFloat,
    bounds = seen.buffers.bounds.address,
    versions = seen.buffers.versions.address,
    own = own,
    coverage = seen.writeCoverage(list),
    chosen = seen.chosen.buffer.output,
    lods = seen.buffers.lods.address,
    hasLods = if (seen.hasLods) 1 else 0)
}


private[scene] object VersionsPass {
  /** versions are wanted from so much nearer to so much farther, in shares of the distance, that they are there before they are drawn */
  private inline val ahead = 0.1

  def shader(rule: LodRule[?]): GlslPiece = new GlslPiece("versions", ArraySeq(GpuStruct[VersionsPush], rule.own),
    s"""// gives: void main()
       |// takes: chosen_version, lod_object, lod_rule, object_bounds, object_groups, places
       |layout(push_constant) uniform Push { VersionsPush push; };
       |${choice(rule)}
       |${main(drawn = "chosen")}
       |""".stripMargin, uses(rule)*)

  /** Of the versions around that which the distance wants the nearest that is ready, and what is wanted is told. */
  def amongReady(rule: LodRule[?]): GlslPiece = new GlslPiece("versions_ready", ArraySeq(GpuStruct[VersionsReadyPush], rule.own),
    s"""// gives: void main()
       |// takes: chosen_version, lod_object, lod_rule, object_bounds, object_groups, places
       |layout(push_constant) uniform Push { VersionsReadyPush pushed; };
       |VersionsPush push = pushed.versions;
       |ReadyVersionsFrame ready = pushed.ready.at[0];
       |${choice(rule)}
       |bool isMade(int version) { return ready.made.at[version].address != uvec2(0); }
       |
       |// of a version without triangles nothing is made
       |bool isReady(int version) { return isMade(version) || push.versions.at[version].indexCount == 0; }
       |
       |// isHeld: something is drawn in another one because this is not ready; a version that was only asked for so far is told once more then
       |void want(int version, bool isHeld) {
       |  int stamp = ${WantedVersions.stampsATime} * ready.time + int(isHeld);
       |  if (atomicMax(ready.stamps.at[version], stamp) >= stamp || isReady(version)) return;
       |  int place = atomicAdd(ready.wanted.at[${WantedVersions.missingWord}], 1);
       |  if (place < ${WantedVersions.mostMissing}) ready.wanted.at[${WantedVersions.headerWords} + place] = version | int(isHeld) << ${WantedVersions.holding.shift};
       |}
       |
       |// those that may be next, whoever comes nearer or goes away; away: to the thing itself, ofNodes: as `NodeLod` measures
       |void wantAround(float away, float ofNodes, ObjectBounds bounds, int chain, ObjectLod lod) {
       |  if (ofNodes * ${1 - ahead} >= lod.end || ofNodes * ${1 + ahead} < lod.comes) return;
       |  ChosenVersion near = byDistance(away * ${1 - ahead}, bounds, chain, lod);
       |  ChosenVersion far = byDistance(away * ${1 + ahead}, bounds, chain, lod);
       |  int last = versionOf(far) + int(eighthsOf(far) > 0);
       |  for (int version = versionOf(near); version <= last; version++) want(version, false);
       |}
       |
       |// of two as near in the chain the finer; -1 for none
       |int madeNear(int version, int chain) {
       |  bool hasCoarser = true;
       |  for (int step = 1; hasCoarser || version - step >= chain; step++) {
       |    if (version - step >= chain && isMade(version - step)) return version - step;
       |    hasCoarser = hasCoarser && !isEnd(version + step);
       |    if (hasCoarser && isMade(version + step)) return version + step;
       |  }
       |  return -1;
       |}
       |
       |// a switch is soft once both are there; what has nothing made of any version is drawn as it is wanted
       |ChosenVersion amongMade(ChosenVersion chosen, int chain) {
       |  int version = versionOf(chosen);
       |  if (version == 0) return chosen;
       |  if (isBetweenVersions(chosen)) {
       |    if (isReady(version) && isReady(version + 1)) return chosen;
       |    version = versionOf(shownWith(chosen, 1));
       |  }
       |  if (!isReady(version)) version = madeNear(version, chain);
       |  if (version < 0) return chosen;
       |  if (isEnding(chosen)) return endingVersion(version, eighthsOf(chosen));
       |  if (isBeginning(chosen)) return beginningVersion(version, eighthsOf(chosen));
       |  return chosenVersion(version, 0);
       |}
       |
       |ChosenVersion drawnOf(ChosenVersion chosen, float away, float ofNodes, ObjectBounds bounds, int chain, ObjectLod lod) {
       |  int kinds = viewKindsOf(bounds);
       |  // what no view sees may be waiting for its versions
       |  bool isMet = (kinds & ${ViewKind.Ray.bit}) != 0;
       |  if (ready.kinds.at[bucketOf(bounds)] == 0 || (kinds != 0 && !isMet)) return chosen;
       |  float fromEye = length(nearOrigin(bounds.metres, bounds.inside, push.origin) - ready.eye) - bounds.radius;
       |  if (fromEye > ready.metres * ${1 + ahead}) return chosen;
       |
       |  bool isHeard = ready.time != 0;
       |  if (isHeard) wantAround(away, ofNodes, bounds, chain, lod);
       |  if (fromEye > ready.metres) return chosen;
       |  ChosenVersion drawn = ready.binds != 0 ? amongMade(chosen, chain) : chosen;
       |  bool isBetween = isBetweenVersions(drawn);
       |  if (isHeard && versionOf(drawn) != 0) {
       |    want(versionOf(drawn), false);
       |    if (isBetween) want(versionOf(drawn) + 1, false);
       |    int whole = versionOf(shownWith(chosen, 1));
       |    if (ready.binds != 0 && whole != 0 && !isReady(whole)) want(whole, true);
       |    if (isMet && versionOf(shownWith(drawn, 1)) != 0) {
       |      atomicAdd(ready.wanted.at[${WantedVersions.thingsWord}], 1);
       |      atomicAdd(ready.wanted.at[${WantedVersions.drawnWord}], isBetween ? 2 : 1);
       |    }
       |  }
       |  return drawn;
       |}
       |
       |${main(drawn = "drawnOf(chosen, toThing, away, bounds, chain, lod)")}
       |""".stripMargin, uses(rule)*)

  private def uses(rule: LodRule[?]): ArraySeq[GlslPiece] = ArraySeq(rule.glsl, ObjectGroups.glsl, ObjectBounds.glsl, ChosenVersion.glsl, ViewGlsl.places)

  /** by the distance alone, over `push` */
  private def choice(rule: LodRule[?]): String =
    s"""layout(buffer_reference, std430, buffer_reference_align = 16) readonly buffer LodOwnAt { ${rule.own.kind.glsl} at; };
       |
       |float distanceTo(ObjectBounds bounds) {
       |  vec3 center = nearOrigin(bounds.metres, bounds.inside, push.origin);
       |  return max(length(center - push.inside) - bounds.radius, 0.0);
       |}
       |
       |bool isEnd(int version) { return isinf(push.versions.at[version].error); }
       |
       |float errorOf(LodObject object, int version) {
       |  float share = push.versions.at[object.chain + version].error;
       |  return isinf(share) ? share : share * object.radius * object.detail;
       |}
       |
       |ChosenVersion byRule(LodObject object) {
       |  float wanted = version(object, LodOwnAt(push.own).at);
       |  int last = 0;
       |  while (float(last + 1) <= wanted && !isEnd(object.chain + last + 1)) last++;
       |  float ofNext = isEnd(object.chain + last + 1) ? 0.0 : clamp(wanted - float(last), 0.0, 0.99);
       |  return chosenVersion(object.chain + last, int(ofNext * 8.0));
       |}
       |
       |ChosenVersion byDistances(float away, int chain, ObjectLod lod) {
       |  float from[${NodeLod.mostDistances + 1}] = float[](lod.second, lod.third, lod.fourth, lod.fifth, ${LodRule.infinite});
       |  int last = 0;
       |  while (away >= from[last] && !isEnd(chain + last + 1)) last++;
       |  if (isinf(from[last]) || isEnd(chain + last + 1)) return chosenVersion(chain + last, 0);
       |  // a wide band does not reach over the switch before
       |  float begin = max(from[last] * (1.0 - lod.band), last == 0 ? 0.0 : from[last - 1]);
       |  float ofNext = away > begin ? (away - begin) / (from[last] - begin) : 0.0;
       |  return chosenVersion(chain + last, min(int(ofNext * 8.0), 7));
       |}
       |
       |ChosenVersion byDistance(float away, ObjectBounds bounds, int chain, ObjectLod lod) {
       |  return isinf(lod.second) ? byRule(LodObject(away, bounds.radius, push.pixelAngle, chain, lod.detail)) : byDistances(away, chain, lod);
       |}
       |""".stripMargin

  /** @param drawn what becomes of `chosen` */
  private def main(drawn: String): String =
    s"""void main() {
       |  int i = objectNumber();
       |  if (i >= push.objects) return;
       |  ObjectBounds bounds = push.bounds.at[i];
       |  int chain = firstVersionOf(bounds);
       |  int coverage = push.coverage.at[bucketOf(bounds)];
       |  if (chain == 0) {
       |    push.chosen.at[i] = chosenVersion(0, 0);
       |    return;
       |  }
       |
       |  float toThing = distanceTo(bounds);
       |  const float infinite = ${LodRule.infinite};
       |  ObjectLod lod = push.hasLods != 0 ? push.lods.at[i] :
       |    ObjectLod(0.0, 0.0, infinite, infinite, 1.0, 0.0, infinite, infinite, infinite, infinite, -1, 0);
       |  // a marking follows what it lies on: its coarser versions sink into it
       |  ChosenVersion chosen = coverage == ${MaterialCoverage.Marking.ordinal} ? chosenVersion(chain, 0) : byDistance(toThing, bounds, chain, lod);
       |  // what the versions of one thing are measured to is one ball
       |  float away = lod.ball >= 0 ? distanceTo(push.bounds.at[lod.ball]) : toThing;
       |  if (away >= lod.end) chosen = chosenVersion(0, 0);
       |  else {
       |    // one formula for both, for where one thing goes over the same metres as another one comes their samples add up to a pixel
       |    bool isComing = away < lod.begin;
       |    float from = isComing ? lod.comes : lod.goes;
       |    float to = isComing ? lod.begin : lod.end;
       |    int over = away > from ? min(int(8.0 * (away - from) / (to - from)), 7) : 0;
       |    // of two versions and nothing the samples cannot be shared
       |    int whole = versionOf(shownWith(chosen, 1));
       |    if (isComing) chosen = beginningVersion(over > 0 ? whole : 0, over);
       |    else if (over > 0) chosen = endingVersion(whole, over);
       |  }
       |  // two versions of what is blended would need an order and a depth of each
       |  if (coverage == ${MaterialCoverage.Blended.ordinal}) chosen = shownWith(chosen, 1);
       |  push.chosen.at[i] = $drawn;
       |}""".stripMargin
}
