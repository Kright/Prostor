package me.kright.prostor.inspector

/** @param count of the numbers; without any the rest means nothing */
final case class NumberSpread(least: Double, most: Double, mean: Double, count: Int) derives CanEqual
