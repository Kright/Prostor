package me.kright.prostor.sky

import me.kright.gametools.mathutil.MathUtil

/** The light of the sun or the moon on its way down through the air, in doubles; the GPU has the same in a table.
 *
 * @param height of the eye above the ground
 * @param rise   the sine of the angle of the body over the horizontal */
final class AirColumn(planet: Planet, height: Double, rise: Double) {
  private val radius = planet.radius + height
  private val horizon = Math.sqrt(height * (2 * planet.radius + height))

  /** what the air leaves of the light; under the horizon the same as at it */
  val transmittance: PerChannel = {
    val along = Math.max(radius * rise, -horizon)
    val outside = planet.airHeight * (2 * planet.radius + planet.airHeight)
    val end = -along + Math.sqrt(along * along + outside - horizon * horizon)
    val lowest = Math.max(-along, 0.0)

    var depth = PerChannel.zero
    var from = 0.0
    for (i <- 1 to 2 * AirColumn.steps) {
      val part = i.toDouble / AirColumn.steps
      val to = if (part <= 1) lowest * (1 - (1 - part) * (1 - part)) else lowest + (end - lowest) * (part - 1) * (part - 1)
      depth += extinction(heightAt(along, (from + to) / 2)) * (to - from)
      from = to
    }
    PerChannel(Math.exp(-depth.r), Math.exp(-depth.g), Math.exp(-depth.b))
  }

  /** how much of a disc stands above the horizon, from 0 to 1
   *
   * @param discRadius radians */
  def shareAbove(discRadius: Double): Double = {
    MathUtil.smoothStep((radius * rise + horizon) / planet.radius / (2 * discRadius) + 0.5)
  }

  private def heightAt(along: Double, metres: Double): Double = {
    val outside = horizon * horizon + metres * (metres + 2 * along)
    Math.max(outside, 0.0) / (Math.sqrt(planet.radius * planet.radius + outside) + planet.radius)
  }

  private def extinction(height: Double): PerChannel = {
    val ozone = Math.max(0.0, 1 - Math.abs(height - planet.ozone.middle) / planet.ozone.halfWidth)
    AirColumn.of(planet.molecules, height) + AirColumn.of(planet.haze, height) + AirColumn.of(planet.fog, height) + planet.ozone.absorption * ozone
  }
}


object AirColumn {
  /** to the lowest place of the way, and as many after it */
  private inline val steps = 32

  private def of(layer: AirLayer, height: Double): PerChannel = layer.extinction * Math.exp(-height / layer.scaleHeight)
}
