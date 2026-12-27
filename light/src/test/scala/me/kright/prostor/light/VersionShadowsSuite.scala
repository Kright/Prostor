package me.kright.prostor.light

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.model.{Material, Model, Placement}
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.VulkanDevice
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

/** Shadows of nodes that are versions of one thing, as the eye comes to them and goes away. */
class VersionShadowsSuite extends SceneSuite {
  private val start = Pga3dPoint(300_000.3, 1.7, -700_000.6)

  private def from(eye: Pga3dPoint) = looking(eye, 1280, 800)

  /** two balls that are one thing, the far one of another mesh and another material */
  private def ball(scene: Scene, center: Pga3dPoint, radius: Double, border: Double)(using VulkanDevice): SceneNode = {
    val both = scene.add(Placement(Pga3dTranslator.addVector(center.toVectorUnsafe).toMotor), name = "ball")
    for ((name, rings) <- ArraySeq("near" -> 24, "far" -> 12)) {
      scene.add(scene.load(Model(TestShapes.sphere(rings = rings), Material(name))), Placement.at(0, 0, 0, scale = radius), under = both)
    }
    scene.lod(both, versionsFrom(border))
    both
  }

  private def versionsFrom(border: Double) = NodeLod(distances = ArraySeq(border), childrenAreVersions = true)

  private val shares = ArraySeq(1.5, 1.1, 0.99, 0.95, 0.94, 0.91, 0.89, 0.6, 0.2)
  /** to the thing and away again, over the band slowly */
  private val walk = shares ++ shares.reverse

  deviceTest("in the sun one of the versions casts in each frame, whatever the maps have kept of the frames before; one that is hidden from shadows casts none once the maps are drawn anew") {
    val towards = TestSuns.at(0.8)
    val (radius, border) = (20.0, 200.0)
    withScope { scope =>
      val sun = scope(new SunScene(glsl, new TestSuns(ArraySeq(TestSuns.sun(towards))), SunShadows(side = 1024, levels = 5), new OneVersion(0)))
      val center = start + Pga3dVector(0, 60, 0)
      val both = ball(sun.scene, center, radius, border)
      val behind = (place = center - towards * (radius + 5), triangle = Pga3dVector.zero)
      val beside = (place = center + Pga3dVector(3 * radius, 0, 0), triangle = Pga3dVector.zero)
      def eyeAt(share: Double): Pga3dPoint = center - Pga3dVector(0, 0, radius + share * border)

      sun.settle(from(eyeAt(walk.head)))
      for (settles <- ArraySeq(false, true); share <- walk) {
        val eye = from(eyeAt(share))
        if (settles) sun.settle(eye)
        val found = sun.frame(eye, ArraySeq(behind, beside))
        assert(found(0) < 0.02 && found(1) > 0.98, s"at $share of the distance of the change: $found")
      }
      for ((share, expected) <- ArraySeq(0.5 -> 0.0, 1.5 -> 1.0)) {
        val eye = from(eyeAt(share))
        sun.scene.seenIn(both.children(1), ViewKind.values*)
        sun.settle(eye)
        sun.scene.seenIn(both.children(1), ViewKind.Display, ViewKind.Mirror, ViewKind.Ray)
        sun.settle(eye)
        assert(Math.abs(sun.frame(eye, ArraySeq(behind)).head - expected) < 0.02, s"at $share of the distance of the change")
      }
    }
  }

  deviceTest("under a lamp too, whose map is kept while the thing changes over") {
    val border = 60.0
    withScope { scope =>
      val night = scope(new LampScene(glsl, LampShadows()))
      val center = start + Pga3dVector(0, 5, 0)
      ball(night.scene, center, radius = 1, border)
      night.light.still.put(0, Lamp(Beam.point(100), LampColor.white, reach = 30), Pga3dTranslator.addVector((center + Pga3dVector(0, 5, 0)).toVectorUnsafe).geometric(TestNight.facing(Pga3dVector(0, -1, 0))))
      val asked = ArraySeq(Pga3dVector(0, -3, 0), Pga3dVector(4, -3, 0)).map(aside => ProbedPlace(center + aside, Pga3dVector.zero, 0))
      var framesWithoutMaps = 0
      for (settles <- ArraySeq(false, true); share <- walk) {
        val eye = from(center - Pga3dVector(0, 0, 1 + share * border))
        if (settles) night.settle(eye)
        val found = night.frame(eye, asked)
        if (night.drawn == 0) framesWithoutMaps += 1
        assert(found(0) < 0.02 && found(1) > 0.98, s"at $share of the distance of the change: $found")
      }
      assert(framesWithoutMaps > 0)
    }
  }
}
