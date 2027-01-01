package me.kright.prostor.region.ground

import me.kright.prostor.region.PlaceIndex
import org.locationtech.jts.algorithm.locate.IndexedPointInAreaLocator
import org.locationtech.jts.geom.{Coordinate, Envelope, Location, Polygon}

import scala.collection.immutable.ArraySeq

/** Finds the polygons that have a place; they may lie over one another. */
private[region] final class PolygonIndex(val polygons: ArraySeq[Polygon]) {
  private val locators = polygons.map(polygon => new IndexedPointInAreaLocator(polygon))
  private val index = new PlaceIndex(polygons.indices)(polygons(_).getEnvelopeInternal.nn)

  /** the last of them, -1 for none */
  def last(x: Double, z: Double): Int = {
    val place = new Coordinate(x, z)
    var found = -1
    for (i <- index.near(new Envelope(place))) if (i > found && locators(i).locate(place) != Location.EXTERIOR) found = i
    found
  }

  def contains(x: Double, z: Double): Boolean = last(x, z) >= 0
}
