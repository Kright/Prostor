package me.kright.prostor.vulkan

import java.math.BigDecimal

/** In thousands: a kB is 1000 B. Not by `String.format`: it takes 20 µs when called so seldom, and a panel has a hundred sizes. */
private[prostor] def sizeText(bytes: Long): String = {
  def in(unit: Double, digits: Int): String = BigDecimal.valueOf(Math.round(bytes / unit * Math.pow(10, digits)), digits).toPlainString.nn

  if (bytes < 1000) s"$bytes B"
  else if (bytes < 1_000_000) s"${in(1e3, digits = 1)} kB"
  else if (bytes < 1_000_000_000) s"${in(1e6, digits = 1)} MB"
  else s"${in(1e9, digits = 2)} GB"
}
