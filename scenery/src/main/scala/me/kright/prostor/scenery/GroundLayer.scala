package me.kright.prostor.scenery

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.{PartModel, PartThing}
import me.kright.prostor.model.{Model, Node, Placement}
import me.kright.prostor.region.surface.DrySummer
import me.kright.prostor.region.*
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.scenery.around.LandSurface
import me.kright.prostor.scenery.streets.{FarGround, RiverLife, StreetMaterials}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** All of the ground: carriageways, pavements, squares, green, bridges, and water.
 *
 * @param custom  of paint on streets
 * @param dryness of [[DrySummer]] */
final class GroundLayer(custom: PaintCustom, dryness: Double = 0) extends SceneryLayer {
  private val solid = StreetMaterials.ground(dryness)

  /** as they paint and drive there, and as dry as it is there */
  def this(region: Region) = this(PaintCustom.at(region.middle), DrySummer.at(region.middle))

  /** from afar no paint is seen */
  override def key: String = s"ground ${GroundLayer.version}.${GroundMap.version}${if (dryness == 0) "" else s" dry $dryness"}"

  override def materials: ArraySeq[MaterialType[?]] = GroundLayer.types

  override def life(app: ProstorApp, region: Region): SceneryLife = new RiverLife(app, region.heights)

  override def things(plan: RegionCell, detail: CellDetail): ArraySeq[PartThing] = {
    if (detail == CellDetail.Far) return ArraySeq(far(plan))
    val surface = RegionSurface.of(plan, custom, isNear = detail == CellDetail.Near)
    val made = ((surface.ground, solid) +: (surface.water, StreetMaterials.stillWater) +: surface.bridges.map((_, solid))) :+ (surface.paint, StreetMaterials.paint) :+ (surface.rails, StreetMaterials.rails)
    val hasLevel = plan.waters.exists(water => water.kind != WaterKind.Stream && water.kind != WaterKind.Basin)
    ArraySeq(alone(plan) {
      Model(new Node(if (hasLevel) GroundLayer.withWater else "ground", parts = made.flatMap((sheet, material) => sheet.parts(material.name, material))))
    })
  }

  override def wide(square: WideSquare): ArraySeq[PartThing] = ArraySeq(PartModel(square.place)(new LandSurface(square, dryness).model))

  private def far(plan: RegionCell): PartModel = alone(plan) {
    val decks = BridgeDeck.of(plan).filterNot(_.isEmpty)
    val ground = new FarGround(GroundPlan.of(plan, isCoarse = true, decks), decks, dryness)
    val (picture, lamps) = ground.pictures
    Model(new Node("ground", parts = ground.relief.parts("far ground", StreetMaterials.far(picture, LandSurface.lampLight, lamps)) ++ ground.bridges.parts("far bridges", solid)))
  }

  private def alone(plan: RegionCell)(make: Arena ?=> Model): PartModel = PartModel(Placement.at(plan.square.middleX, 0, plan.square.middleZ))(make)
}


object GroundLayer {
  /** of far ground: `LayerVersionsSuite` */
  val version = 2
  /** the root of a cell with a river, a lake or a sea, by which [[RiverLife]] knows it; a brook and a basin have no [[RegionHeights.water]] */
  private[scenery] val withWater = "ground with water"
  val types: ArraySeq[MaterialType[?]] = StreetMaterials.types
}
