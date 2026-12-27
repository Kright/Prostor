package me.kright.prostor.light

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dVector}
import me.kright.prostor.view.GlslDeviceSuite
import me.kright.prostor.light.lamp.PackedAreas
import me.kright.prostor.model.{Placement, SeenArea}
import me.kright.prostor.scene.TestScenes
import me.kright.prostor.vulkan.VulkanTestData.withScope

import org.scalactic.Tolerance

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** the size of a lens as shaders find it */
class PackedAreasSuite extends GlslDeviceSuite, Tolerance {
  private val axes = ArraySeq(Pga3dVector(1, 0, 0), Pga3dVector(0, 1, 0), Pga3dVector(0, 0, 1))
  private val turned = Placement(TestScenes.at(5, 6, 7).pose.geometric(TestNight.facing(Pga3dVector(0.6, 0, 0.8))), scale = 2)

  private def row(area: SeenArea, place: Placement = Placement.id): LampRow = LampRow.of(Lamp(Beam.point(1)), BeamPictures.none, place, area)

  deviceTest("areas from 4 mm across to 280 m, each axis to a five hundredth of the largest") {
    withScope { _ =>
      val random = new Random(3)
      val areas = ArraySeq.fill(200) {
        val size = Math.pow(10, random.between(-4.8, 4.8))
        SeenArea(size, size * random.between(0.1, 1.0), size * random.between(0.1, 1.0))
      } ++ ArraySeq(0.5, 1.0, 511.4 / 512, 511.6 / 512, 0.9999, 2.0).map(SeenArea(_, 0.5, 0.5))
      val questions = for (area <- areas; axis <- axes) yield LampQuestion(row(area), axis, width = 0)
      val found = answers(questions, "vec4(lensArea(from.lamp, from.direction), lensWidth(from.lamp), 0.0, 0.0)", LightGlsl.lampLens)
      for ((area, k) <- areas.zipWithIndex; (expected, i) <- Seq(area.x, area.y, area.z).zipWithIndex) {
        assert(found(3 * k + i).x.toDouble === expected +- (area.x.max(area.y) / 500), s"$area")
        assert(found(3 * k + i).y.toDouble === Math.sqrt(4 * area.x.max(area.y).max(area.z) / Math.PI) +- 0.002 * Math.sqrt(area.x.max(area.y)), s"$area")
      }
    }
  }

  deviceTest("a flat lens turned and scaled is seen by the cosine, from its side a tenth of it is left") {
    withScope { _ =>
      val ahead = Pga3dVector(0.6, 0, 0.8)
      val aside = Pga3dVector(0.8, 0, -0.6)
      val angles = ArraySeq(0.0, 0.5, 1.0, 1.4, 1.5, Math.PI / 2, 2.5)
      val questions = angles.map(angle => LampQuestion(row(SeenArea.disc(1), turned), ahead * Math.cos(angle) + aside * Math.sin(angle), width = 0))
      val found = answers(questions, "vec4(lensArea(from.lamp, from.direction), 0.0, 0.0, 0.0)", LightGlsl.lampLens)
      for ((angle, answer) <- angles.zip(found)) assert(answer.x.toDouble === Math.PI * Math.max(Math.abs(Math.cos(angle)), 0.1) +- 0.01, s"$angle rad")
    }
  }

  test("nothing stays nothing, less than the least and more than the most do not") {
    assert(PackedAreas(SeenArea.none) == 0)
    assert(PackedAreas(SeenArea(1e-30, 0, 0)) == 1 && PackedAreas(SeenArea(0, 0, 1e-9)) == 1 << 18)
    assert(PackedAreas(SeenArea(1e30, 1e30, 0)) == (511 | 511 << 9 | 31 << 27))
  }
}
