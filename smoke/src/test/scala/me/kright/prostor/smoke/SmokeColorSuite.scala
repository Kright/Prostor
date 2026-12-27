package me.kright.prostor.smoke

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class SmokeColorSuite extends VulkanGlslSuite {
  private val eye = Pga3dPoint(203.3, 1.4, -541.9)
  private val display = TestSmoke.display(eye)
  private val white = TestPuffs.smooth
  private val blueless = white.copy(color = SmokeColor(0.99, 0.99, 0.5))
  private val ahead = ArraySeq(TestSmoke.way(display, 0, 0, 100))
  /** of a glass beside the eye */
  private val aside = ahead.map(way => way.copy(place = way.place + Pga3dVector(0.5, 0, 0)))
  private def sunlit = new PlainEnvironment(Radiance(0, 0, 0), Radiance(0, 0, 0), DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(60_000, 60_000, 60_000)))

  /** @param amount m² of a ball of 2 m */
  private def light(kind: SmokeKind, amount: Double, ways: ArraySeq[SkyQuestion])(using VulkanDevice): Pga3dVector = withScope { scope =>
    scope(new TestSmoke(TestPuffs.motion(kind, ArraySeq(TestPuffs.puff(eye + Pga3dVector(0, 0, 10), radius = 2, amount))), glsl, sunlit)).given_(display, ways).head
  }

  deviceTest("grains that take blue give a cloud less of it, the more the deeper it is, in a mirror too; red and green stay") {
    for (ways <- ArraySeq(ahead, aside)) {
      val shares = for (amount <- ArraySeq(1.0, 40.0)) yield {
        val (plain, tinted) = (light(white, amount, ways), light(blueless, amount, ways))
        assert(Math.abs(tinted.x / plain.x - 1) < 0.01 && Math.abs(tinted.y / plain.y - 1) < 0.01)
        tinted.z / plain.z
      }
      info(shares.map(share => f"$share%.3f").mkString(" "))
      assert(shares(0) > 0.4 && shares(0) < 0.52 && shares(1) < shares(0) - 0.05)
    }
  }

  deviceTest("where white smoke and that of a colour mix, their light is between that of both") {
    withScope { scope =>
      val motion = TestPuffs.motion(white, ArraySeq(TestPuffs.puff(eye + Pga3dVector(0, 0, 10), radius = 2, amount = 5)))
      motion.source(blueless).puffs.add(TestPuffs.puff(eye + Pga3dVector(0, 0, 10), radius = 2, amount = 5))
      val mixed = scope(new TestSmoke(motion, glsl, sunlit)).given_(display, ahead).head.z
      val (plain, tinted) = (light(white, 10, ahead).z, light(blueless, 10, ahead).z)
      assert(mixed < 0.95 * plain && mixed > 1.05 * tinted, s"$plain $mixed $tinted")
    }
  }
}
