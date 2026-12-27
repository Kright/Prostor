package me.kright.prostor.engine

import me.kright.prostor.view.LineColor
import me.kright.prostor.text.TextAlign
import me.kright.prostor.vulkan.VulkanRecord

/** `120 fps   GPU 3.4 ms   CPU 1.1 ms`, means of half a second, in a corner of the picture without any panel.
 *
 * The GPU is what the card has worked on a frame, the sum of its passes; the CPU is what the thread of the loop has worked in a turn, the program with it, without its waits for the
 * card, the display and `rateLimit`. The larger of them bounds the frames, not their sum. Work beside the loop is in neither. */
final class AppPace(app: ProstorApp) {
  private[engine] val rate, gpu, cpu = new java.lang.StringBuilder("–")
  private var shownNs = System.nanoTime()
  private var countedNumber = 0L
  private var frames, turns = 0
  private var periodNs, gpuNs, cpuNs = 0L

  /** Once a frame between `nextFrame` and `draw`, on the display in the middle. The numbers stand still at their right ends, so nothing trembles.
   *
   * @param x    a share of the width, the left end
   * @param y    a share of the height, the middle of the line
   * @param size of the text, a share of the height */
  def draw(x: Double = 0.02, y: Double = 0.03, size: Double = 0.021, color: LineColor = LineColor.white): Unit = {
    count()
    if (System.nanoTime() - shownNs > AppPace.shownForNs && frames > 0) refresh()

    val letter = size / app.middleDisplay.aspect
    def at(text: CharSequence, letters: Double, align: TextAlign): Unit = app.text.line(text, x + letters * letter, y, size, color, align)
    at(rate, 2, TextAlign.Right)
    at("fps", 2.3, TextAlign.Left)
    at("GPU", 4.6, TextAlign.Left)
    at(gpu, 9.5, TextAlign.Right)
    at("ms", 9.8, TextAlign.Left)
    at("CPU", 12.1, TextAlign.Left)
    at(cpu, 17, TextAlign.Right)
    at("ms", 17.3, TextAlign.Left)
  }

  /** the turn before, and the frames that the GPU has done since */
  private def count(): Unit = {
    turns += 1
    cpuNs += app.workedNs
    val history = app.frames.history
    var i = 0
    while (i < history.length) {
      val frame = history(i)
      if (frame.number > countedNumber) {
        countedNumber = frame.number
        if (frame.periodNs != VulkanRecord.unknown) {
          frames += 1
          periodNs += frame.periodNs
          gpuNs = VulkanRecord.sum(gpuNs, frame.gpuNs)
        }
      }
      i += 1
    }
  }

  private def refresh(): Unit = {
    rate.setLength(0)
    rate.append(Math.round(frames * 1e9 / periodNs))
    // on a device without timestamps it stays unknown
    if (gpuNs != VulkanRecord.unknown) writeTenths(gpu, gpuNs * 1e-5 / frames)
    writeTenths(cpu, cpuNs * 1e-5 / turns)
    shownNs = System.nanoTime()
    frames = 0
    turns = 0
    periodNs = 0
    gpuNs = 0
    cpuNs = 0
  }

  private def writeTenths(to: java.lang.StringBuilder, value: Double): Unit = {
    val rounded = Math.round(value)
    to.setLength(0)
    to.append(rounded / 10).append('.').append(rounded % 10)
  }
}


private object AppPace {
  /** faster than this nobody reads */
  private inline val shownForNs = 500_000_000L
}
