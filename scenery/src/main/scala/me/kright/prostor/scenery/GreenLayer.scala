package me.kright.prostor.scenery

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.PartThing
import me.kright.prostor.nature.Plants
import me.kright.prostor.region.surface.DrySummer
import me.kright.prostor.region.{DrivingSide, Region, RegionCell, RegionSolid}
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.scenery.around.LandTrees
import me.kright.prostor.scenery.green.{ContactShade, FarCrowns, GreenLife, GreenPlan, ThingMaterial}

import scala.collection.immutable.ArraySeq

/** What grows and stands in streets, gardens and fields: trees, bushes, lamps, benches, cars and trains that wait. What needs a turn of the loop, the wind and the night, is [[GreenLife]]; who drives is of the [[TrafficLayer]].
 *
 * @param isLeftHand whether they drive on the left there: [[DrivingSide]]
 * @param isDry      whether its trees are those of a dry summer: [[DrySummer]] */
final class GreenLayer(isLeftHand: Boolean, isDry: Boolean = false) extends SceneryLayer {
  def this(region: Region) = this(DrivingSide.isLeftAt(region.middle), DrySummer.at(region.middle) > 0.5)

  /** from afar only crowns of trees are seen */
  override def key: String = s"green ${GreenLayer.version}${if (isDry) " dry" else ""}"

  override def materials: ArraySeq[MaterialType[?]] = GreenLayer.types

  override def life(app: ProstorApp, region: Region): SceneryLife = new GreenLife(app)

  override def things(cell: RegionCell, detail: CellDetail): ArraySeq[PartThing] = {
    lazy val made = new GreenPlan(cell, isLeftHand, isDry)
    detail match {
      case CellDetail.Near => made.standing(areAll = true).things ++ made.streets.large.things ++ made.streets.small.things ++ made.cars.things ++ made.trains.things ++
        ArraySeq(made.streets.large, made.streets.small, made.cars, made.trains).flatMap(ContactShade.under)
      case CellDetail.Middle => made.standing(areAll = false).things ++ made.streets.large.things ++ made.cars.things ++ made.trains.things
      case CellDetail.Far => FarCrowns.things(cell, isDry)
    }
  }

  /** Beside the region they are of the same plants as in it; in it the tops of woods are of the ground, and a tree alone is less than a pixel. */
  override def wide(square: WideSquare): ArraySeq[PartThing] = LandTrees.of(square, isDry)

  /** the trunks of trees, posts, benches, cars and wagons that stand */
  override def solids(cell: RegionCell): ArraySeq[RegionSolid] = {
    val made = new GreenPlan(cell, isLeftHand, isDry)
    val trunks = for (tree <- made.trees if !tree.tree.isBush) yield
      RegionSolid(tree.place.at(cell.heights.land(tree.place.x, tree.place.z)), radius = tree.tree.kind.trunkRadius * tree.scale, height = tree.height)
    trunks ++ ArraySeq(made.streets.large, made.streets.small, made.cars, made.trains).flatMap(ContactShade.solids)
  }
}


object GreenLayer {
  /** of far crowns: `LayerVersionsSuite` */
  val version = 2
  val types: ArraySeq[MaterialType[?]] = Plants.types ++ ArraySeq(ThingMaterial.materialType, ContactShade.materialType)
}
