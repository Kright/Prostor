package me.kright.prostor.light

import me.kright.prostor.light.shadow.{ShadowAtlas, ShadowTile}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

class ShadowAtlasAllocationSuite extends VulkanGlslSuite, VulkanAllocationTests {
  deviceTest("a frame in which a page comes and goes, tiles are drawn and copied allocates nothing once warm") {
    withScope { scope =>
      val atlas = scope(new ShadowAtlas("test/atlas", pageLimit = 2))
      val flat = scope(new FlatDepth(glsl))
      val still = atlas.take(1024)
      val rectangles = new VulkanCopyRectangles
      requireQuiet(frame(atlas, flat, still, rectangles, _))
    }
  }

  private def frame(atlas: ShadowAtlas, flat: FlatDepth, still: ShadowTile, rectangles: VulkanCopyRectangles, i: Int)(using VulkanDevice): Unit = {
    val large = atlas.take(2048)
    val shown = atlas.take(64)
    val (from, to) = (atlas.pageOf(still), atlas.pageOf(shown))
    rectangles.clear()
    rectangles.add(still.x + i % 64, still.y, shown.x, shown.y, width = 64, height = 64)
    device.queue.run("test/frame") { list =>
      val pass = from.continued(list)
      list.render(pass) { render =>
        render.within(still.x, still.y, still.side, still.side)
        render.clearDepth(0f)
        flat.draw(render, pass, depth = 0.5f)
      }
      list.copy(from.image.whole, to.image.whole, rectangles)
      list.render(to.kept, shown.x, shown.y, shown.side, shown.side)(render => flat.draw(render, to.kept, depth = 0.6f))
    }.await()
    atlas.give(large)
    atlas.give(shown)
  }
}
