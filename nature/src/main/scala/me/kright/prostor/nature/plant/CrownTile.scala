package me.kright.prostor.nature.plant

import me.kright.prostor.nature.{LandPoint, WoodsPlan}

/** A square of a [[CrownMap]], counted by [[run]] beside the loop. */
private[nature] final class CrownTile(plan: WoodsPlan, val column: Int, val row: Int) extends Runnable {
  /** half floats, four a texel */
  private val numbers = new Array[Short](4 * CrownMap.tile * CrownMap.tile)
  private var failure: Throwable | Null = null
  @volatile private var isCounted = false

  /** what went wrong in [[run]] is thrown here */
  def isMade: Boolean = isCounted && {
    if (failure != null) throw new IllegalStateException("the crowns of a wood", failure)
    true
  }

  /** of what [[isMade]] */
  def halves: Array[Short] = numbers

  override def run(): Unit = {
    try count() catch { case e: Throwable => failure = e }
    isCounted = true
  }

  private def count(): Unit = {
    val point = new LandPoint
    val crowns = new Array[Double](4)
    var i = 0
    while (i < CrownMap.tile * CrownMap.tile) {
      plan.crownsAt((column * CrownMap.tile + i % CrownMap.tile) * CrownMap.texel, (row * CrownMap.tile + i / CrownMap.tile) * CrownMap.texel, point, crowns)
      var channel = 0
      while (channel < 4) {
        numbers(4 * i + channel) = java.lang.Float.floatToFloat16(crowns(channel).toFloat)
        channel += 1
      }
      i += 1
    }
  }
}
