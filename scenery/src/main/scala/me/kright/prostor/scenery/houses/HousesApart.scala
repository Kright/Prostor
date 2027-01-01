package me.kright.prostor.scenery.houses

import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq

/** In an old town the map often tells a whole block as one house: here it is a row of them again, each with a height, a roof and colours of its own. */
object HousesApart {
  def of(plan: RegionCell): ArraySeq[Building] = {
    val large = plan.buildings.filter(_.shape.area > 60)
    val sloping = if (large.isEmpty) 0.0 else large.count(isPitched).toDouble / large.length
    if (sloping < 0.35) return plan.buildings
    val wholes = plan.buildings.groupBy(_.whole).filter(_._2.length > 1).keySet
    plan.buildings.flatMap(house => if (wholes.contains(house.whole) || !isRow(house)) ArraySeq(house) else apart(house))
  }

  private def isPitched(house: Building): Boolean = house.roofHeight > 0.5 && house.roof != RoofShape.Skillion

  private def isRow(house: Building): Boolean = {
    val isOfTown = house.kind == BuildingKind.Apartments || house.kind == BuildingKind.Commercial
    isOfTown && isPitched(house) && house.minHeight == 0 && house.levels >= 2 && house.levels <= 7 && house.shape.area > 380 && house.name.isEmpty && house.isRoofGuessed
  }

  private def apart(house: Building): ArraySeq[Building] = {
    val chance = new HouseChance(house.id)
    val shapes = HouseRow.of(HouseOutline.simplified(house.shape, 0.3), i => chance.between(100 + i, 11, 23))
    if (shapes.length == 1) ArraySeq(house) else shapes.zipWithIndex.map { (shape, i) =>
      // below 0 are those that no map gives; the last two bits are the kind of the thing, as in the ids of a map
      val id = -((house.whole >> 2) * 256 + i) * 4 + (house.whole & 3)
      val own = new HouseChance(id)
      val eaves = house.eaves + (if (own.of(50) < 0.12) -house.kind.levelHeight else 0.0) + own.between(51, -0.9, 0.9)
      val rise = Math.clamp(0.5 * widthOf(shape) * own.between(52, 0.62, 0.95), 2.0, 7.5)
      house.copy(id = id, whole = id, shape = shape, height = Math.max(eaves, 4) + rise, roofHeight = rise,
        levels = Math.max(1, Math.round(house.levels + (eaves - house.eaves) / house.kind.levelHeight).toInt))
    }
  }

  /** of the narrowest strip along one of its walls that holds it */
  private def widthOf(shape: GroundShape): Double = {
    val outline = shape.outline
    (0 until outline.size).iterator.map { i =>
      val way = outline((i + 1) % outline.size) - outline(i)
      val across = way.right * (1 / Math.max(way.length, 1e-6))
      val offs = (0 until outline.size).map(k => outline(k).x * across.x + outline(k).z * across.z)
      offs.max - offs.min
    }.min
  }
}
