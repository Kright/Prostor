package me.kright.prostor.region.site

import me.kright.prostor.region.GroundPoint

import scala.util.hashing.byteswap64

/** Numbers from 0 to 1 that follow from a place or a thing of the map alone, so a city is the same at each start.
 *
 * @param about what is asked: another word, another number */
object Chance {
  def at(place: GroundPoint, about: String): Double = of(Math.round(place.x * 64) * 0x9E3779B97F4A7C15L + Math.round(place.z * 64), about)

  def of(number: Long, about: String): Double = of(byteswap64(number) + about.hashCode)

  def of(number: Long): Double = (byteswap64(number) >>> 11) / (1L << 53).toDouble
}
