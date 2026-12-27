package me.kright.prostor.light

import me.kright.prostor.scene.SceneSuite
import me.kright.prostor.view.HdrTestPixels
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

/** Maps of shadows and pieces of meshes in one scene: a caster goes whole. */
class MeshletsLightSuite extends SceneSuite {
  for (hasSun <- ArraySeq(true, false)) {
    deviceTest(s"a road in the light of ${if (hasSun) "a sun" else "lamps"} with shadows, and in a mirror, is the same with pieces, bit for bit") {
      withScope { scope =>
        val environment = if (hasSun) new TestSuns(ArraySeq(TestSuns.sun(TestSuns.at(0.7)))) else TestNight.clear
        val road = new MirroredRoad(scope, glsl, environment, hasSun, hasMeshlets = true)

        def shown(cullsMeshlets: Boolean, skipsCovered: Boolean): (pixels: HdrTestPixels, culled: Int) = {
          road.scene.cullsMeshlets = cullsMeshlets
          road.scene.skipsCovered = skipsCovered
          var list: VulkanCommandList | Null = null
          val pixels = road.drawn(s"meshlets_${hasSun}_${cullsMeshlets}_$skipsCovered")((ofFrame, _) => list = ofFrame)
          val record = list.nn.record
          (pixels, (0 until record.rowCount).count(row => record.labelOf(row).startsWith("meshlets/cull")))
        }

        val whole = shown(cullsMeshlets = false, skipsCovered = false)
        assert(whole.culled == 0)
        for (skipsCovered <- ArraySeq(false, true)) {
          val pieces = shown(cullsMeshlets = true, skipsCovered)
          assert((pieces.culled >= 2) == hasCount, "the display and the mirror")
          requireEqual(whole.pixels, pieces.pixels, s"skips $skipsCovered")
        }
      }
    }
  }
}
