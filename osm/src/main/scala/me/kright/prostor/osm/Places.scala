package me.kright.prostor.osm


import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq

/** Some that are good to begin with. Their names are as [[PlainName]] has them. */
object Places {
  /** the Charles Bridge between the Old Town and the hill with the castle */
  val prague: Place = Place.around("prague", GeoPoint.ofDegrees(50.0870, 14.4110), 2000)

  /** a small old town within its walls, over the valley of a river */
  val rothenburg: Place = Place.around("rothenburg", GeoPoint.ofDegrees(49.3775, 10.1790), 2000)

  /** Midtown, from the Empire State Building to Central Park */
  val manhattan: Place = Place.around("manhattan", GeoPoint.ofDegrees(40.7560, -73.9800), 2000)

  /** Hampstead Garden Suburb in London: houses with gardens and a wood */
  val suburb: Place = Place.around("suburb", GeoPoint.ofDegrees(51.5800, -0.1880), 2000)

  /** a walled town on a rock in the sea, under a mountain */
  val dubrovnik: Place = Place.around("dubrovnik", GeoPoint.ofDegrees(42.6410, 18.1120), 2500)

  /** islands with canals for streets, in a lagoon */
  val venice: Place = Place.around("venice", GeoPoint.ofDegrees(45.4350, 12.3370), 2500)

  /** towers between steep hills and the beach of Botafogo, Rio de Janeiro */
  val rio: Place = Place.around("rio", GeoPoint.ofDegrees(-22.9540, -43.1720), 3000)

  /** the whole city between two rivers, 20 km wide: its extract is that of Serbia, 230 MB */
  val belgrade: Place = Place.around("belgrade", GeoPoint.ofDegrees(44.8000, 20.4400), 20_000)

  /** all within the ring road, 31 x 38 km, as much as its extract of 82 MB has */
  val moscow: Place = Place("moscow", GeoPoint.ofDegrees(55.7420, 37.6050), halfX = 15_500, halfZ = 19_000)

  val all: ArraySeq[Place] = ArraySeq(prague, rothenburg, manhattan, suburb, dubrovnik, venice, rio, belgrade, moscow)

  /** null for none of them */
  def named(name: String): Place | Null = all.find(_.name.equalsIgnoreCase(name)).orNull
}
