package me.kright.prostor.scenery

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.PartThing
import me.kright.prostor.region.{DrivingSide, Region, RegionCell}
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.scenery.green.{ContactShade, ThingMaterial, WalkerMaterial}

import scala.collection.immutable.ArraySeq

/** Who is on the way around the eye: cars, trams, trains, boats and people. No cell has anything of it.
 *
 * @param isLeftHand whether they drive on the left there: [[DrivingSide]] */
final class TrafficLayer(isLeftHand: Boolean, custom: TrafficCustom) extends SceneryLayer {
  def this(region: Region) = this(DrivingSide.isLeftAt(region.middle), TrafficCustom.at(region.middle))

  override def key: String = ""

  override def materials: ArraySeq[MaterialType[?]] = TrafficLayer.types

  override def things(cell: RegionCell, detail: CellDetail): ArraySeq[PartThing] = ArraySeq.empty

  override def life(app: ProstorApp, region: Region): TrafficLife = new TrafficLife(app, region, isLeftHand, custom)
}


object TrafficLayer {
  val types: ArraySeq[MaterialType[?]] = ArraySeq(ThingMaterial.materialType, WalkerMaterial.materialType, ContactShade.materialType)
}
