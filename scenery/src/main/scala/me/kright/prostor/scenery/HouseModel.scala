package me.kright.prostor.scenery

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.model.*
import me.kright.prostor.region.*
import me.kright.prostor.scenery.houses.{HouseMaker, HouseMesh}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** One house with the facade that [[HouseLayer]] would give it, for any place in any scene: the app has to know `HouseLayer.types`. Its windows are lit by a [[HouseLamps]]. */
object HouseModel {
  /** Counted from the foot of the house, with x to the east and z to the south. It may be turned about y as one likes, but not leaned: windows are upright.
   *
   * @param house  by its corners around any place; [[Building.foot]] tells which of them is the middle
   * @param below  metres that its walls go down into a slope
   * @param street the way to its street, of any length: doors are on that side. Null for that to which the roof falls
   * @param place  on the Earth, for the colours and roofs of the land; null for the middle of Europe
   * @param look   as that of a [[HouseLayer]], by the one it has by its data and by lot */
  def of(house: Building, below: Double = 0.5, street: GroundPoint | Null = null, place: GeoPoint | Null = null, detail: CellDetail = CellDetail.Near,
         look: (Building, HouseLook) => HouseLook = (_, usual) => usual)(using Arena): Model = {
    // the mesh is counted from the middle of its cell
    val square = RegionCell.at(GroundPoint(0, 0))
    val middle = GroundPoint(square.middleX, square.middleZ)
    val here = house.copy(shape = house.shape.from(house.foot - middle), foot = middle)
    val cell = RegionCell(square, RegionHeights.level(0), buildings = ArraySeq(here), streets = ArraySeq(streetBefore(here, if (street == null) house.roofFall else street)), place = place)
    val mesh = new HouseMesh(middle)
    new HouseMaker(cell, detail, mesh, look, below).build()
    mesh.turnable("house")
  }

  /** along the side of the house that looks there most, 7 m from it */
  private def streetBefore(house: Building, way: GroundPoint): Street = {
    val towards = way * (1 / Math.max(way.length, 1e-9))
    val corners = house.shape.outline
    val sides = for (i <- 0 until corners.size) yield (corners(i), corners((i + 1) % corners.size))
    val (from, to) = sides.maxBy { (from, to) =>
      val out = (to - from).right
      out.x * towards.x + out.z * towards.z
    }
    val away = (to - from).right * (7 / Math.max((to - from).length, 1e-9))
    Street.of(new GroundLine(FlatArray(from + away, to + away)))
  }
}
