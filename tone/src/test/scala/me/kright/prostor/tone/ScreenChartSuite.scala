package me.kright.prostor.tone

import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class ScreenChartSuite extends VulkanGlslSuite {
  private val (width, height) = (640, 400)

  /** cd/m² of a pixel at a share of the width and the height */
  private def seen(screen: Screen)(using VulkanDevice): (Double, Double) => Seq[Double] = withScope { scope =>
    val shown = scope(new VulkanImage(VulkanImageInfo("chart", VulkanFormat.Rgba32Float, width, height, target = true)))
    val chart = scope(new ScreenChart(glsl))
    device.queue.run("test/chart")(chart.draw(_, shown, screen))
    val texels = PaintedPictures.floatsOf(shown.whole)
    (x, y) => ReferenceScreen.nits(screen, Seq.tabulate(3)(channel => texels(((y * height).toInt * width + (x * width).toInt) * 4 + channel).toDouble))
  }

  private val screens = ArraySeq(Screen.neutral, Screen(VulkanSignal.Srgb10, white = 100), Screen(VulkanSignal.Hdr10, peak = 1000), Screen(VulkanSignal.ScRgb, white = 150, peak = 700))
  private val marks = ArraySeq.tabulate(5)(i => 0.125 + 0.75 * (i + 0.5) / 5)

  deviceTest("each mark is brighter than the one before, the first a thousandth of white at most, and black lifts them all") {
    for (screen <- screens) {
      val at = seen(screen)
      val lights = marks.map(at(_, 1.0 / 6)(1))
      assert(lights.zip(lights.drop(1)).forall((darker, brighter) => brighter > 1.5 * darker) && lights.head > 0 && lights.head < 0.001 * screen.white, screen)
      assert(at(0.5, 0.01).max < 1e-3)
      val lifted = seen(screen.copy(black = 0.2))
      assert(lifted(marks(0), 1.0 / 6)(1) > 0.2 && Math.abs(lifted(0.5, 0.01)(1) - 0.2) < 0.01, screen)
    }
  }

  deviceTest("the grey patch is as bright as the lines around it, and gamma changes the patch alone") {
    for (screen <- screens; (gamma, isAlike) <- ArraySeq((1.0, true), (1.2, false))) {
      val at = seen(screen.copy(gamma = gamma))
      val lines = (0 until 20).map(i => at(0.35, 0.45 + i.toDouble / height)(1)).sum / 20
      val patch = at(0.5, 0.5)(1)
      assert(Math.abs(lines - screen.white / 2) < 0.003 * screen.white, screen)
      assert((Math.abs(patch / lines - 1) < 0.005) == isAlike, screen)
    }
  }

  deviceTest("the squares of the peak are in the brightest a signal of HDR can say, on sRGB there are none; both edges have the same bars") {
    for (screen <- screens) {
      val at = seen(screen)
      val squares = ArraySeq.tabulate(40)(i => at(0.42 + 0.004 * i, 0.8)(1))
      assert(Math.abs(squares.min / screen.peak - 1) < 0.01, screen)
      assert(if (screen.signal.isHdr) squares.max > 9900 else squares.max < 1.001 * squares.min, screen)
      for (i <- 0 until 7) assert(at(0.01, (i + 0.5) / 7) == at(0.99, (i + 0.5) / 7))
      assert(Math.abs(at(0.01, 0.05)(1) / screen.white - 1) < 0.005 && Math.abs(at(0.01, 0.35)(1) / screen.white - 0.18) < 0.002)
    }
  }
}
