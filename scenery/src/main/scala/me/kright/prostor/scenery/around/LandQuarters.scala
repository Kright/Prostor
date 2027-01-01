package me.kright.prostor.scenery.around

import me.kright.gametools.mathutil.FastRange

import scala.collection.mutable

/** The towns around a city are parted into quarters: each has its own direction, and lots in rows between streets, as many as its houses want. By numbers alone. For one thread. */
final class LandQuarters(land: LandAround) {
  private val made = mutable.LongMap[LandQuarter]()

  /** the one whose middle is the nearest */
  def at(x: Double, z: Double): LandQuarter = {
    var nearest: LandQuarter | Null = null
    var least = Double.PositiveInfinity
    val (column, row) = (Math.floor(x / LandQuarters.side).toInt, Math.floor(z / LandQuarters.side).toInt)
    for (i <- FastRange(9)) {
      val one = of(column + i % 3 - 1, row + i / 3 - 1)
      val far = one.squareTo(x, z)
      if (far < least) {
        least = far
        nearest = one
      }
    }
    nearest.nn
  }

  /** all that may touch a square */
  def within(x: Double, z: Double, side: Double): Iterator[LandQuarter] = {
    def numbers(from: Double): Range = Math.floor(from / LandQuarters.side).toInt - 1 to Math.floor((from + side) / LandQuarters.side).toInt + 1
    for (row <- numbers(z).iterator; column <- numbers(x)) yield of(column, row)
  }

  private def of(column: Int, row: Int): LandQuarter = made.getOrElseUpdate(column.toLong << 32 | row & 0xffffffffL, {
    val seed = LandParcels.hash(column + 5003, row)
    val (x, z) = ((column + 0.1 + 0.8 * LandParcels.share(seed, 1)) * LandQuarters.side, (row + 0.1 + 0.8 * LandParcels.share(seed, 2)) * LandQuarters.side)
    new LandQuarter(seed, x, z, land.town(x, z), land.roadAngle(x, z))
  })
}


private object LandQuarters {
  /** metres from one to the next */
  private inline val side = 430.0
}
