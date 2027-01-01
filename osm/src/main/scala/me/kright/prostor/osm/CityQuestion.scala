package me.kright.prostor.osm

import scala.collection.immutable.ArraySeq

/** `Paris, US` taken apart. */
private[osm] final class CityQuestion(text: String) {
  private val parts = ArraySeq.from(text.split(',')).map(PlainName.of)
  val name: String = parts.headOption.getOrElse("")
  private val lands = parts.drop(1).filter(_.nonEmpty)

  /** by the country and the region alone */
  def fits(city: City): Boolean = lands.forall(land => PlainName.of(city.region).startsWith(land) || city.countries.exists(LandNames.plain(_).exists(_.startsWith(land))))
}
