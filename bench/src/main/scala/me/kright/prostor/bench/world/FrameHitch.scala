package me.kright.prostor.bench.world

/** A frame that came late: the one before it was shown again.
 *
 * @param refreshes that the one before stood, 2 or more
 * @param why       what took longer than it does in the median frame */
final case class FrameHitch(frame: Int, seconds: Double, refreshes: Int, why: String) derives CanEqual
