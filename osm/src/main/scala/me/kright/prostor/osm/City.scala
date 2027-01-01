package me.kright.prostor.osm

import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq

/** A larger town of the world, by Natural Earth.
 *
 * @param middle     a point of the town, mostly within 1 km of its heart
 * @param countries  two letters of ISO 3166: one, or those that hold it and claim it, by the alphabet
 * @param isDisputed its title names the region and no country
 * @param region     a state or a province, empty if it is not known
 * @param population with the towns grown together with it, about the year 2010; 0 if it is not known
 * @param otherNames in other languages and of other times
 * @param title      in English, and [[Cities.named]] finds this one by it and none of its namesakes: `Paris, France`, `Springfield, Illinois, United States`, `Sevastopol, Crimea` */
final case class City(name: String, middle: GeoPoint, countries: ArraySeq[String], isDisputed: Boolean, region: String, population: Int, otherNames: ArraySeq[String], title: String) derives CanEqual {
  private[osm] val plainNames: ArraySeq[String] = (name +: otherNames).map(PlainName.of).distinct

  /** the one of [[Places]] that is this city, null for most */
  val known: Place | Null = Places.all.find(place => plainNames.contains(place.name) && place.frame.toGround(middle).length < 10_000).orNull

  /** @param size metres along a side, for all but those of [[Places]], which have their own */
  def place(size: Double): Place = if (known != null) known else Place.around(title, middle, size)
}
