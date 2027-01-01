package me.kright.prostor.region.surface

import me.kright.gametools.mathutil.MathUtil.{interpolate, smoothStep}
import me.kright.prostor.model.LinearColor
import me.kright.prostor.region.{GeoPoint, GroundCover}

import scala.collection.immutable.ArraySeq

/** Lands where grass is yellow in June, scrub is grey and rock is pale: where they are, and what becomes there of the colours of [[GroundCover]]s, which are of the middle of Europe. */
object DrySummer {
  // south, north, west, east, degrees
  private val lands = ArraySeq((13.0, 44.0, -19.0, 62.0), (20.0, 43.0, -126.0, -102.0), (-38.0, -16.0, -76.0, -67.0), (-35.5, -15.0, 10.0, 28.0), (-39.0, -15.0, 110.0, 146.0))
  /** degrees from the border of a land to where it is quite dry; to the east and the west, where it is a coast or mountains, half of it */
  private inline val wide = 6.0

  /** From 0 to 1 by sixteenths.
   *
   * @param place null for one that is nowhere: 0 */
  def at(place: GeoPoint | Null): Double = if (place == null) 0 else {
    val (latitude, longitude) = (place.latitudeDegrees, place.longitudeDegrees)
    val within = lands.iterator.map((south, north, west, east) => Math.min(Math.min(latitude - south, north - latitude), 2 * Math.min(longitude - west, east - longitude))).max
    Math.rint(16 * smoothStep(0, wide, within)) / 16
  }

  /** Where it is quite dry a colour is as light as it was, times `ofLight`, by a `share`, and by the rest as it was: a field stays apart from its neighbours. Of a yard it is the gardens alone, for stones stay as they are. */
  def tint(cover: GroundCover): (ofLight: LinearColor, share: Double) = cover match {
    case GroundCover.Lawn => (LinearColor(2.3, 2.05, 0.95), 0.6)
    case GroundCover.Meadow => (LinearColor(2.75, 2.25, 1.15), 0.85)
    case GroundCover.Litter => (LinearColor(2.6, 2.3, 1.3), 0.8)
    case GroundCover.Field => (LinearColor(2.25, 1.8, 0.95), 0.75)
    case GroundCover.Yard => (LinearColor(2.75, 2.25, 1.2), 0.85)
    case GroundCover.Waste => (LinearColor(1.9, 1.55, 1.0), 0.7)
    case GroundCover.Rock => (LinearColor(1.6, 1.43, 1.18), 0.8)
    case GroundCover.Dirt | GroundCover.Gravel => (LinearColor(1.6, 1.35, 1.0), 0.7)
    case _ => (LinearColor.white, 0)
  }

  /** as `dried` of the shader of the ground does it
   *
   * @param dryness as [[at]] tells */
  def tinted(color: LinearColor, cover: GroundCover, dryness: Double): LinearColor = if (dryness == 0) color else {
    val (ofLight, share) = tint(cover)
    val light = 0.3 * color.r + 0.6 * color.g + 0.1 * color.b
    def mixed(own: Double, times: Double): Double = interpolate(own, light * times, share * dryness)
    LinearColor(mixed(color.r, ofLight.r), mixed(color.g, ofLight.g), mixed(color.b, ofLight.b))
  }
}
