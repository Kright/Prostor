package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.SoundAir

/** The low-pass that a way through the air is, by its length: it takes as much as the air does where the air takes 6 dB, and nearly so around. */
private[sound] final class AirTable(val air: SoundAir) {
  /** by the square root of metres, as [[StateFilter.warped]] */
  private val warped = Array.tabulate(AirTable.size + 1)(i => StateFilter.warped(AirTable.edge(air, metres = AirTable.metresAt(i))))
  /** neper of power a metre for the middle of what is heard, 1 kHz */
  val loss: Double = air.lossDb(1000) / 10 * Math.log(10)

  def lowPass(metres: Double): Double = {
    val at = Math.min(Math.sqrt(metres) * AirTable.perRoot, AirTable.size - 1e-6)
    val row = at.toInt
    warped(row) + (at - row) * (warped(row + 1) - warped(row))
  }
}


private[sound] object AirTable {
  private inline val size = 600
  /** 22 km for the last */
  private inline val perRoot = 4.0

  private def metresAt(row: Int): Double = (row / perRoot) * (row / perRoot)

  /** where a filter of Butterworth of second order has lost 3 dB, if it loses 6 where the air does */
  private def edge(air: SoundAir, metres: Double): Double = {
    val loss = 6 / Math.max(metres, 1e-9)
    var low = 10.0
    var high = 200_000.0
    for (_ <- 0 until 40) {
      val middle = Math.sqrt(low * high)
      if (air.lossDb(middle) < loss) low = middle else high = middle
    }
    low / 1.3145
  }
}
