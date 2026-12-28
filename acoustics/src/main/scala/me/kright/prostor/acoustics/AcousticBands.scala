package me.kright.prostor.acoustics

/** A number for each third of what is heard: up to 800 Hz, up to 8 kHz, and above. */
final case class AcousticBands(low: Double, middle: Double, high: Double) derives CanEqual {
  def isWithin(least: Double, most: Double): Boolean = low >= least && low <= most && middle >= least && middle <= most && high >= least && high <= most
}
