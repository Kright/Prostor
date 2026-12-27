package me.kright.prostor.scene.cull

import me.kright.prostor.view.GpuPlaces.*
import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.{computeProgram, LodRule, MaterialCoverage, NodeLod, SceneSelection}
import me.kright.prostor.scene.gpu.{ObjectBounds, ObjectLod}
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuUntypedAddress}
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanCommandList, VulkanDevice}

import scala.collection.immutable.ArraySeq

/** Chooses a version for every object, those behind the viewer too. */
private[scene] final class VersionsPass(rule: LodRule[?], compiler: ShaderCompiler)(using VulkanDevice) extends AutoCloseable {
  private val program = compiler.computeProgram("scene/versions", VersionsPass.shader(rule))

  def record(list: VulkanCommandList, seen: SceneSelection): Unit = {
    val bounds = seen.buffers.bounds
    val versions = seen.buffers.versions
    val chosen = seen.chosen.buffer
    val viewpoint = seen.viewpoint
    list.reads(bounds).reads(versions).reads(seen.buffers.lods).writes(chosen).compute("versions") { compute =>
      compute.bind(program)
      compute.push(VersionsPush(
        origin = viewpoint.origin.wholeMetres,
        objects = seen.objectCount,
        inside = viewpoint.sizesFrom - viewpoint.origin,
        pixelAngle = viewpoint.sizeAngle.toFloat,
        bounds = bounds.address,
        versions = versions.address,
        own = GpuUntypedAddress(rule.write(list).bits),
        coverage = seen.writeCoverage(list),
        chosen = chosen.output,
        lods = seen.buffers.lods.address,
        hasLods = if (seen.hasLods) 1 else 0))
      ObjectGroups.dispatch(compute, seen.objectCount)
    }
  }

  override def close(): Unit = program.close()
}


private[scene] object VersionsPass {
  def shader(rule: LodRule[?]): GlslPiece = new GlslPiece("versions", ArraySeq(GpuStruct[VersionsPush], rule.own),
    s"""// gives: void main()
       |// takes: chosen_version, lod_object, lod_rule, object_bounds, object_groups, places
       |layout(buffer_reference, std430, buffer_reference_align = 16) readonly buffer LodOwnAt { ${rule.own.kind.glsl} at; };
       |layout(push_constant) uniform Push { VersionsPush push; };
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
       |void main() {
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
       |  float away = distanceTo(bounds);
       |  const float infinite = ${LodRule.infinite};
       |  ObjectLod lod = push.hasLods != 0 ? push.lods.at[i] :
       |    ObjectLod(0.0, 0.0, infinite, infinite, 1.0, 0.0, infinite, infinite, infinite, infinite, -1, 0);
       |  // a marking follows what it lies on: its coarser versions sink into it
       |  ChosenVersion chosen = chosenVersion(chain, 0);
       |  if (coverage != ${MaterialCoverage.Marking.ordinal}) {
       |    chosen = isinf(lod.second) ? byRule(LodObject(away, bounds.radius, push.pixelAngle, chain, lod.detail)) : byDistances(away, chain, lod);
       |  }
       |  // what the versions of one thing are measured to is one ball
       |  if (lod.ball >= 0) away = distanceTo(push.bounds.at[lod.ball]);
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
       |  push.chosen.at[i] = coverage == ${MaterialCoverage.Blended.ordinal} ? shownWith(chosen, 1) : chosen;
       |}
       |""".stripMargin, rule.glsl, ObjectGroups.glsl, ObjectBounds.glsl, ChosenVersion.glsl, ViewGlsl.places)
}
