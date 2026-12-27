package me.kright.prostor.inspector

import imgui.ImGui

/** a line of times, a point a frame, the last of them at the right */
private[inspector] final class FramePlot(name: String, capacity: Int) {
  /** in a ring */
  private val valuesMs = new Array[Float](capacity)
  private var next = 0
  private var scaleMs = 0f
  private var title = ""

  /** @param ns below 0 if nobody knows, drawn as 0 */
  def add(ns: Long): Unit = {
    valuesMs(next) = Math.max(ns, 0L) * 1e-6f
    next = (next + 1) % capacity
  }

  /** @param width in pixels, as the height is */
  def draw(width: Float, height: Float): Unit = {
    val scale = FramePlot.scaleFor(highest)
    if (scale != scaleMs) {
      scaleMs = scale
      title = s"$name, 0 to ${if (scale < 1f) scale else scale.toInt} ms"
    }
    ImGui.plotLines("##plot", valuesMs, capacity, next, title, 0f, scaleMs, width, height)
  }

  private def highest: Float = {
    var ms = 0f
    var i = 0
    while (i < capacity) {
      ms = Math.max(ms, valuesMs(i))
      i += 1
    }
    ms
  }
}


private[inspector] object FramePlot {
  /** the lowest of 0.1, 0.2, 0.5, 1, 2, 5… with room for it: a scale that follows the highest jumps, and nobody can read it */
  def scaleFor(highestMs: Float): Float = {
    var scale = 0.1f
    var step = 0
    while (highestMs > scale) {
      scale *= (if (step % 3 == 1) 2.5f else 2f)
      step += 1
    }
    scale
  }
}
