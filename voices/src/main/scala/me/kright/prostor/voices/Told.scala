package me.kright.prostor.voices

/** What a game tells a voice, within what it can bear: a filter that has eaten what is no number is deaf for good. */
private[voices] object Told {
  /** what is no number is the least */
  def within(value: Double, least: Double, most: Double): Double = if (value >= least) Math.min(value, most) else least
}
