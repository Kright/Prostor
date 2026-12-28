package me.kright.prostor.acoustics

import me.kright.prostor.acoustics.PhononSimulator.bands

/** What still flies among the walls at some time after a sound at the listener that sends 1, and where: the energy of the sound is carried by the rays. What has left into the open is not in it. */
private[acoustics] final class Flight {
  /** as `IPLFlight` has them */
  val numbers: Array[Float] = new Array[Float](Flight.size)

  /** were the walls perfect mirrors */
  def share: Double = numbers(0)

  def energy(band: Int): Double = numbers(1 + band)

  /** metres from the listener, of the middle; 0 for x, 1 for y, 2 for z */
  def middle(axis: Int): Double = numbers(1 + bands + axis) / share

  /** m², around the middle: xx, yy, zz, xy, xz, yz */
  def spread(i: Int): Double = {
    val (one, other) = Flight.axes(i)
    numbers(4 + bands + i) / share - middle(one) * middle(other)
  }

  /** m³, of the box that is as widely filled: evenly, the mean square around the middle is a twelfth of the square of a length */
  def volume: Double = if (share <= 0) 0 else {
    val (xx, yy, zz, xy, xz, yz) = (spread(0), spread(1), spread(2), spread(3), spread(4), spread(5))
    val product = xx * (yy * zz - yz * yz) - xy * (xy * zz - yz * xz) + xz * (xy * yz - yy * xz)
    Math.sqrt(12.0 * 12 * 12 * Math.max(product, 0))
  }
}


private[acoustics] object Flight {
  inline val size = 13
  private val axes = Array((0, 0), (1, 1), (2, 2), (0, 1), (0, 2), (1, 2))
}
