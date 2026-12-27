package me.kright.prostor.engine

import me.kright.prostor.sky.Almanac

import java.time.Instant

object TestPlace {
  val moscow: Almanac = Almanac(latitude = 0.973, longitude = 0.657)
  val summerDay: Instant = Instant.parse("2026-06-21T10:00:00Z").nn
}
