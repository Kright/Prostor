package me.kright.prostor.acoustics

import me.kright.prostor.acoustics.PhononSimulator.{apart, bands}

/** What flies among the walls in a part of the time that a response has, a mean over some runs of the rays.
 *
 * @param from  of the whole time
 * @param until of the whole time */
private[acoustics] final class FlyingPart(simulator: PhononSimulator, from: Double, until: Double) {
  private val times = Math.round(from * simulator.times).toInt until Math.round(until * simulator.times).toInt
  /** seconds after the sound */
  val middle: Double = (times.start + times.end) / 2.0 * apart

  /** of a sound that sends 1 */
  val energy: Array[Double] = new Array[Double](bands)

  /** by the last run alone */
  def lastEnergy(band: Int): Double = times.map(simulator.flights(_).energy(band)).sum / times.size

  /** m³, that it fills, each run weighted with what flies; [[volume]] tells it */
  private var share, filled = 0.0

  def volume: Double = if (share > 0) filled / share else 0

  /** @param part of the mean that is the last run's */
  def follow(part: Double): Unit = {
    for (band <- energy.indices) energy(band) += (lastEnergy(band) - energy(band)) * part
    share += (times.map(simulator.flights(_).share).sum - share) * part
    filled += (times.map(i => simulator.flights(i).share * simulator.flights(i).volume).sum - filled) * part
  }

  /** What the last run has found of a sound there, a second, over that of the sound a metre away.
   *
   * @param rate a second, by which it dies
   * @param at   seconds after the sound, for which it is told */
  def heard(place: Int, band: Int, rate: Double, at: Double): Double = {
    def of(part: Range): Double = part.map(simulator.energy(place, _, band)).sum / part.map(i => Math.exp(-rate * ((i + 0.5) * apart - at))).sum / apart
    // the less by the two halves: where the rays have died out by chance or into the open nothing comes back
    val (early, late) = times.splitAt(times.size / 2)
    Math.min(of(early), of(late))
  }
}
