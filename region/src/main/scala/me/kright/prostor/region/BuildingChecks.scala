package me.kright.prostor.region

import org.locationtech.jts.operation.overlayng.OverlayNG

import scala.collection.immutable.ArraySeq

/** Finds what is wrong with houses of a list, and which houses stand in the way of others. */
private[region] object BuildingChecks {
  def nameOf(house: Building): String =
    if (house.name.nonEmpty) s"house '${house.name}'" else f"house ${house.id} at ${house.shape.outline(0).x}%.1f, ${house.shape.outline(0).z}%.1f"

  /** throws for the first mistake */
  def check(houses: ArraySeq[Building]): Unit = {
    val ids = houses.groupBy(_.id)
    for (house <- houses) {
      house.shape.requireSimple(nameOf(house))
      require(house.height > house.minHeight && house.height < 2000, s"${nameOf(house)} goes from ${house.minHeight} to ${house.height} m")
      require((house.foot - house.shape.middle).length < 250, s"${nameOf(house)} has its foot at ${house.foot.x}, ${house.foot.z}, far from its corners: a region wants both in metres of the region")
      val same = ids(house.id)
      require(same.length == 1, s"${nameOf(same(0))} and ${nameOf(same.last)} have one id, ${house.id}")
    }
    val tree = new HousesInPlace(houses)
    for (house <- houses; other <- tree.inPlaceOf(house.shape) if other.whole != house.whole && other.id != house.id && other.minHeight < house.height - 0.1 && house.minHeight < other.height - 0.1)
      throw new IllegalArgumentException(s"${nameOf(house)} and ${nameOf(other)} stand in one place: parts of one house have the same `whole`")
  }
}


/** Which houses stand in the place of a shape: with more than a quarter of the smaller of both. */
private[region] final class HousesInPlace(houses: ArraySeq[Building]) {
  private val index = new PlaceIndex(houses)(house => Jts.box(house.shape.outline))

  def inPlaceOf(shape: GroundShape): ArraySeq[Building] = {
    val own = shape.toJts
    index.near(Jts.box(shape.outline)).filter(house => Jts.overlay(own, house.shape.toJts, OverlayNG.INTERSECTION).getArea > 0.25 * Math.min(shape.area, house.shape.area)).to(ArraySeq)
  }

  def contains(place: GroundPoint): Boolean = index.near(place).exists(_.shape.contains(place.x, place.z))
}
