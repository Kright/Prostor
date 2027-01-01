package me.kright.prostor.loading

import me.kright.prostor.scene.SceneLimits

/** By how much nearer to the eye finer forms of a [[CellWorld]] have to end, for all that is wanted to have room. Reckoned from what the squares that came took, and not from what is full
 * now: so it changes before the memory is short, and comes back when there is room. */
private[loading] final class CellMemory(levels: Int, limits: SceneLimits) {
  private val sums = Array.fill(levels)(SceneNeed.zero)
  private val counts = new Array[Int](levels)
  /** the last that was known */
  private val means = Array.fill(levels)(SceneNeed.zero)

  var coarser = 1.0

  def add(level: Int, squares: Int, need: SceneNeed): Unit = {
    sums(level) += need
    counts(level) += squares
    if (counts(level) > 0) means(level) = sums(level) * (1.0 / counts(level))
  }

  def remove(level: Int, squares: Int, need: SceneNeed): Unit = add(level, -squares, need * -1)

  /** @param wanted squares by levels, as things are
   * @param rest   what is wanted beside them
   * @return whether [[coarser]] is another one now */
  def fit(wanted: Array[Int], rest: SceneNeed): Boolean = {
    val before = coarser
    if (shareOf(wanted, rest, times = 1) > 1) grow()
    // the squares within a circle grow by no more than its area
    else if (coarser > 1 && shareOf(wanted, rest, times = CellMemory.step * CellMemory.step) <= 1) coarser = if (coarser < CellMemory.step * 1.01) 1 else coarser / CellMemory.step
    coarser != before
  }

  def canGrow: Boolean = coarser < CellMemory.most

  def grow(): Unit = coarser = Math.min(CellMemory.most, coarser * CellMemory.step)

  private def shareOf(wanted: Array[Int], rest: SceneNeed, times: Double): Double = {
    var sum = rest
    for (level <- wanted.indices) sum += means(level) * (wanted(level) * (if (level == 0) 1 else times))
    sum.shareOf(limits)
  }
}


private[loading] object CellMemory {
  private inline val step = 1.25
  /** then near forms of 500 m end at 125 */
  private inline val most = 4.0
}
