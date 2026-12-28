package me.kright.prostor.raytracing

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.{TestCameras, Viewpoint}
import me.kright.prostor.scene.{LodRule, SceneGlsl, SceneSuite}
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{VulkanDevice, VulkanProgram, VulkanRays}

import scala.util.Random

/** Scenes that rays go through. */
trait FollowedSceneSuite extends SceneSuite, VulkanRays {
  protected def metProgram()(using VulkanDevice): VulkanProgram = computeProgram("#extension GL_EXT_ray_query : require\n" + pushing[MetPush](
    """if (i >= push.count) return;
      |  TestRay ray = push.rays.at[i];
      |  rayQueryEXT query;
      |  rayQueryInitializeEXT(query, accelerationStructureEXT(push.through), gl_RayFlagsOpaqueEXT, rayMaskOf(sideOfWhole), ray.from, 0.0, ray.along, ray.metres);
      |  while (rayQueryProceedEXT(query)) {}
      |  MetThing met = MetThing(-1.0, -1, -1, 0);
      |  if (rayQueryGetIntersectionTypeEXT(query, true) == gl_RayQueryCommittedIntersectionTriangleEXT) {
      |    int thing = int(rayQueryGetIntersectionInstanceShaderBindingTableRecordOffsetEXT(query, true));
      |    met = MetThing(rayQueryGetIntersectionTEXT(query, true), rayQueryGetIntersectionInstanceCustomIndexEXT(query, true), rayVersionOf(thing), int(isRayGlass(thing)));
      |  }
      |  push.met.at[i] = met;""".stripMargin, functions = SceneGlsl.shownSide.text + RayThing.glsl.text))

  protected def withFollowed(lods: LodRule[?], hasMeshlets: Boolean = false)(body: FollowedScene => Unit)(using VulkanDevice): Unit =
    withScope(scope => body(new FollowedScene(scope, glsl, scope(metProgram()), lods, small, hasMeshlets)))

  protected def around(random: Random, count: Int): Seq[Pga3dVector] = Seq.fill(count)(TestCameras.vector(random, 1).normalizedByNorm)

  /** each ray meets the thing that is nearest to the viewpoint, in the version that displays show
   *
   * @param slots that rays may meet
   * @return how many have met something */
  protected def requireRight(followed: FollowedScene, viewpoint: Viewpoint, along: Seq[Pga3dVector], slots: Seq[Int] => Seq[Int] = identity)(using VulkanDevice): Int = {
    val (met, shown) = followed.met(viewpoint, along)
    val possible = slots(followed.slots(shown.size))
    var sure = 0
    for ((direction, found) <- along.zip(met)) {
      val expected = followed.nearest(possible, shown, viewpoint.position, direction)
      if (!expected.unsure) {
        sure += 1
        assert((found.thing, found.metres > 0) == (expected.slot, expected.slot >= 0), s"$direction: $found, $expected")
        if (expected.slot >= 0) {
          assert(found.version == shown(expected.slot) && Math.abs(found.metres - expected.metres) < 1e-3 * (1 + expected.metres), s"$direction: $found, $expected")
        }
      }
    }
    assert(sure > along.size / 2)
    met.count(_.metres > 0)
  }
}
