package me.kright.prostor.nature.ground

/** How far from the eye the ground is drawn by each level, metres by [[GroundWindows.distance]]. From `slides` to `slid` of that its cells go over into those of the next one, so
 * where patches of two sizes meet both have the coarser cells. */
private[nature] final class WindowReaches {
  import WindowReaches.*

  private val now = new Array[Double](WindowLevel.count)
  /** the same for shaders */
  val floats: Array[Float] = new Array[Float](WindowLevel.count)

  /** 0 for a level that is not drawn */
  def apply(level: Int): Double = now(level)

  /** At once down to what is there, slowly up to it.
   *
   * @param whole metres from the eye to the nearest place that each window does not have
   * @param share of the way up that goes by in this frame */
  def follow(whole: Array[Double], share: Double): Unit = {
    var level = now.length - 1
    while (level >= 0) {
      val patch = patchOf(level)
      val byWindow = Math.min(nominal(level), whole(level) - 2 * patch - 2 * WindowLevel.texelOf(level))
      val byNext = if (level == now.length - 1) byWindow else slides * now(level + 1) - 2 * patch
      val most = Math.max(Math.min(byWindow, byNext), 0)
      now(level) = Math.min(most, now(level) + (most - now(level)) * share)
      floats(level) = now(level).toFloat
      level -= 1
    }
  }
}


private[nature] object WindowReaches {
  inline val slides = 0.72
  inline val slid = 0.97
  /** cells of a patch along its side */
  inline val cells = 16

  /** metres along the side of a patch */
  def patchOf(level: Int): Double = cells * cellOf(level)

  /** metres: a cell has two texels of a window */
  def cellOf(level: Int): Double = 2 * WindowLevel.texelOf(level)

  /** with a window that is whole all around */
  def nominal(level: Int): Double = (if (level == WindowLevel.count - 1) 5.2 else 5) * patchOf(level)
}
