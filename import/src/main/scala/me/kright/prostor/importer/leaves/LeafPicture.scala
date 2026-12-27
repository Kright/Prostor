package me.kright.prostor.importer.leaves

/** Holds which share of the light still passes each pixel. */
final class LeafPicture {
  private var clear = new Array[Float](0)
  private var width, height = 0

  /** all light passes; the memory is taken once for many looks */
  def reset(width: Int, height: Int): Unit = {
    this.width = width
    this.height = height
    if (clear.length < width * height) clear = new Array[Float](width * height)
    java.util.Arrays.fill(clear, 0, width * height, 1.0f)
  }

  /**
   * Puts a triangle behind all those before it; its corners are in pixels.
   *
   * @return how many pixels of light it takes, by their middles
   */
  def cover(opacity: Double, ax: Double, ay: Double, bx: Double, by: Double, cx: Double, cy: Double): Double = {
    val area = (bx - ax) * (cy - ay) - (cx - ax) * (by - ay)
    val side = Math.signum(area)
    val firstX = Math.max(0, Math.ceil(Math.min(ax, Math.min(bx, cx)) - 0.5).toInt)
    val firstY = Math.max(0, Math.ceil(Math.min(ay, Math.min(by, cy)) - 0.5).toInt)
    val lastX = Math.min(width - 1, Math.floor(Math.max(ax, Math.max(bx, cx)) - 0.5).toInt)
    val lastY = Math.min(height - 1, Math.floor(Math.max(ay, Math.max(by, cy)) - 0.5).toInt)
    var taken = 0.0
    if (area != 0.0) {
      var y = firstY
      while (y <= lastY) {
        val py = y + 0.5
        var x = firstX
        while (x <= lastX) {
          val px = x + 0.5
          if (side * ((bx - ax) * (py - ay) - (px - ax) * (by - ay)) >= 0 &&
            side * ((cx - bx) * (py - by) - (px - bx) * (cy - by)) >= 0 &&
            side * ((ax - cx) * (py - cy) - (px - cx) * (ay - cy)) >= 0) {
            val here = clear(y * width + x) * opacity
            clear(y * width + x) -= here.toFloat
            taken += here
          }
          x += 1
        }
        y += 1
      }
    }
    taken
  }
}
