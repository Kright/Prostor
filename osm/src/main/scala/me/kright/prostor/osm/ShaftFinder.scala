package me.kright.prostor.osm

import me.kright.prostor.region.*
import org.locationtech.jts.geom.Geometry
import org.locationtech.jts.operation.overlayng.OverlayNG

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** What the map leaves out under parts of houses: the shaft of a tower of which it has the top alone, the ground floor of a house whose parts begin at the first.
 *
 * What is held on two sides is a passage or a bridge, what hangs low beside its house a balcony, and a roof stands on posts: under them is air.
 *
 * @param buildings all that may stand under a part */
private[osm] final class ShaftFinder(buildings: ArraySeq[Building]) {
  private val places = new PlaceIndex(buildings)(building => Jts.box(building.shape.outline))
  /** a relation may have several outlines, each a house with a foot of its own */
  private val ofHouses: Map[(Long, GroundPoint), ArraySeq[Building]] = buildings.groupBy(building => (building.whole, building.foot))

  /** what stands from `bottom` to `top`, metres over the foot of the house; none lies in another or in a part */
  def of(house: MapArea): ArraySeq[(shape: GroundShape, bottom: Double, top: Double)] = {
    val parts = ofHouses.getOrElse((house.id.code, house.shape.middle), ArraySeq.empty[Building])
    if (!parts.exists(_.minHeight > ShaftFinder.lowest)) return ArraySeq.empty
    val isInTheAir = parts.forall(_.minHeight > ShaftFinder.lowest)
    val loose = for (part <- parts if part.minHeight > ShaftFinder.lowest && part.kind != BuildingKind.Canopy && part.height - part.minHeight > 1.2; region = openUnder(part, isInTheAir) if !region.isEmpty) yield (region, part.minHeight)
    if (loose.isEmpty) return ArraySeq.empty

    val found = mutable.ArrayBuffer.empty[(shape: GroundShape, bottom: Double, top: Double)]
    def fill(region: Geometry, top: Double): Unit = {
      val near = (around(region).filter(_.minHeight < top - 0.1).map(other => (other.shape.toJts: Geometry, other.eaves, other.height)) ++ found.map(one => (one.shape.toJts: Geometry, one.top, one.top)).toArray).sortBy(-_(1))
      var left = region
      var highest = 0.0
      for ((shape, eaves, height) <- near) {
        val over = Jts.overlay(left, shape, OverlayNG.INTERSECTION)
        if (over.getArea > region.getArea * 0.1) highest = Math.max(highest, height)
        if (top - height > 0.3) add(over, eaves, top)
        left = Jts.overlay(left, shape, OverlayNG.DIFFERENCE)
      }
      // a deck that is wider than the shaft under it
      if (highest < top / 2) add(left, 0, top)
    }
    def add(region: Geometry, bottom: Double, top: Double): Unit =
      for (shape <- GroundShape.of(region) if !shape.toJts.buffer(-0.5).nn.isEmpty) found += ((shape = shape, bottom = bottom, top = top))

    if (isInTheAir) fill(house.shape.toJts, loose.map(_(1)).min)
    else {
      // those that touch stand on one shaft up to the lowest of them
      val all = Jts.union(loose.map(_(0)))
      for (i <- 0 until all.getNumGeometries; region = all.getGeometryN(i).nn) fill(region, loose.iterator.filter(_(0).intersects(region)).map(_(1)).min)
    }
    for ((region, top) <- loose.sortBy(_(1))) fill(region, top)
    ArraySeq.from(found)
  }

  /** the ground under a part where nothing carries it; empty if it is held from the sides */
  private def openUnder(part: Building, isInTheAir: Boolean): Geometry = {
    val shape = part.shape.toJts
    val beside = Jts.union(around(shape).filter(other => other.minHeight < part.minHeight - 0.1 && other.height > part.minHeight - 1.5).map(_.shape.toJts))
    // borders of parts are drawn by hand, and a hand's breadth is no gap
    val region = Jts.overlay(Jts.overlay(shape, beside, OverlayNG.DIFFERENCE).buffer(-0.3).nn.buffer(0.3).nn, shape, OverlayNG.INTERSECTION)
    if (region.isEmpty || isInTheAir) return region
    // a turret at the corner of a tower is held by it
    if (region.getArea < 5) return Jts.factory.createPolygon().nn
    val held = region.getBoundary.nn.intersection(beside.buffer(0.5)).nn
    val isLoose = held.isEmpty || held.buffer(0.5).nn.getNumGeometries == 1 && part.minHeight > 10 && held.getLength < 0.4 * region.getLength
    if (isLoose) region else Jts.factory.createPolygon().nn
  }

  private def around(shape: Geometry): ArraySeq[Building] = ArraySeq.from(places.near(shape.getEnvelopeInternal.nn))
}


private object ShaftFinder {
  /** metres: what begins no higher stands on the ground */
  private val lowest = 1.0
}
