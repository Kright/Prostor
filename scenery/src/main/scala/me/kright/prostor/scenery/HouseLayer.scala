package me.kright.prostor.scenery

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.{PartModel, PartThing}
import me.kright.prostor.model.*
import me.kright.prostor.region.{Building, GroundPoint, Region, RegionCell}
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.scenery.houses.{HouseMaker, HouseMaterial, HouseMesh}

import scala.collection.immutable.ArraySeq

/** All houses, with their roofs, and walls and fences.
 *
 * @param name of the look, another one for each: far houses are kept by it
 * @param look of a house, by the one it has by its data and by lot; asked on many threads */
final class HouseLayer(name: String)(look: (Building, HouseLook) => HouseLook) extends SceneryLayer {
  /** each house as it is told, or as one may guess */
  def this() = this("usual")((_, usual) => usual)

  override def key: String = s"houses ${HouseLayer.version} $name"

  override def materials: ArraySeq[MaterialType[?]] = HouseLayer.types

  override def life(app: ProstorApp, region: Region): SceneryLife = new HouseLamps(app)

  override def things(cell: RegionCell, detail: CellDetail): ArraySeq[PartThing] = {
    val made = new HouseMesh(GroundPoint(cell.square.middleX, cell.square.middleZ))
    new HouseMaker(cell, detail, made, look).build()
    modelOf(made, Placement.at(cell.square.middleX, 0, cell.square.middleZ))
  }

  /** In the region the large ones alone: the others are roofs in the picture of the ground. */
  override def wide(square: WideSquare): ArraySeq[PartThing] = {
    val made = new HouseMesh(GroundPoint(square.square.middleX, square.square.middleZ))
    for (plan <- square.town) new HouseMaker(plan, CellDetail.Far, made, look).build()
    if (square.hasCells && square.square.side <= HouseLayer.farthest) for (cell <- square.cells) new HouseMaker(square.region.cell(cell), CellDetail.Far, made, look).build(HouseLayer.isLarge)
    modelOf(made, square.place)
  }

  private def modelOf(houses: HouseMesh, place: Placement): ArraySeq[PartThing] =
    if (houses.isEmpty) ArraySeq.empty
    else ArraySeq(PartModel(place)(Model(Node("houses", parts = ArraySeq(MeshPart(houses.mesh("houses"), HouseMaterial.material, limits = LodLimits(most = 1)))))))
}


object HouseLayer {
  /** metres along a side of a square that has them */
  private inline val farthest = 2000.0

  /** more than two pixels from where such a square is seen */
  private def isLarge(house: Building): Boolean = house.shape.area > 250 || house.height > 12

  /** of far houses: `LayerVersionsSuite` */
  val version = 3
  val types: ArraySeq[MaterialType[?]] = ArraySeq(HouseMaterial.materialType)
}
