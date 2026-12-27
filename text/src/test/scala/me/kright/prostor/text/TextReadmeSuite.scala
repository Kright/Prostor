package me.kright.prostor.text

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.LineColor
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq
import scala.util.Using

class TextReadmeSuite extends VulkanGlslSuite {
  deviceTest("the example of the README") {
    Using.resource(new CloseableScope) { scope =>
      val glsl = scope(new ShadercCompiler)
      val shown = scope(new VulkanImage(VulkanImageInfo("shown", VulkanFormat.Rgba8, 640, 360, target = true)))
      val cleared = new VulkanRenderPass("cleared", ArraySeq(VulkanAttachment(shown.whole, VulkanLoad.Clear(0.2f, 0.3f, 0.4f, 1f))))
      val clock = new StringBuilder("0:59")

      val over = new VulkanRenderPass("text", ArraySeq(VulkanAttachment(shown.whole, VulkanLoad.Keep)))
      val text = scope(new ScreenText(glsl))
      text.prepare(ArraySeq(over.targets))

      for (frame <- 0 until 3) {
        text.clear()
        text.line("3 of 10", y = 0.1)
        text.line("Все фонари горят", size = 0.1, color = LineColor(1, 0.8, 0.2))
        text.line(clock, x = 0.97, y = 0.95, align = TextAlign.Right)
        device.queue.run("frame") { list =>
          list.render(cleared)(_ => ())
          text.draw(list, over, x = 0, y = 0, width = 640, height = 360)
        }
      }

      val seen = VulkanTestPixels.of(shown.whole).save("the example of the README")
      assert(seen.all.exists((x, y) => y < 60 && seen.rgba(x, y)(0) > 250) && seen.all.exists((x, y) => x > 540 && y > 320 && seen.rgba(x, y)(0) > 250))
    }
  }
}
