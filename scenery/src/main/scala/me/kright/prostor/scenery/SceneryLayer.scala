package me.kright.prostor.scenery

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.PartThing
import me.kright.prostor.nature.Nature
import me.kright.prostor.region.{Region, RegionCell, RegionSolid}
import me.kright.prostor.scene.MaterialType

import scala.collection.immutable.ArraySeq

/** One kind of what is drawn of a region: its ground with the streets, its houses, what grows and stands in it, or something of the program's own.
 *
 * It never changes, and knows neither the region nor the app it is used with, so one may serve several of both; what changes belongs to its [[SceneryLife]]. */
trait SceneryLayer {
  /** Its name, its settings and the version of its code, for who keeps its far forms on the disk: who makes others has another. Empty for one that has none. */
  def key: String

  /** its own types, for the `types` of the app: a [[Scenery]] refuses an app without them */
  def materials: ArraySeq[MaterialType[?]] = ArraySeq.empty

  /** What of it stands in a cell: a pure function, asked on many threads at once.
   *
   * What is made for this cell alone is a `PartModel` placed at the middle of the cell, at height 0, so that vertices lie near its zero. What repeats in the region is a `PartFile` of one `ModelSource`: it is on the card once.
   * **From afar all is `PartModel`**, each at one place, or the cell is refused, for all of them are joined into one, and only what is the same in each run, for it is kept: no address of the card. A life tells such things to the nodes that have come. */
  def things(cell: RegionCell, detail: CellDetail): ArraySeq[PartThing]

  /** What of it is seen of a square so far away that its cells are too many, or of one beside the region. All is `PartModel` at one place, as from afar, but in a square that is near. */
  def wide(square: WideSquare): ArraySeq[PartThing] = ArraySeq.empty

  /** Whom it lets nobody go through, beside houses and rails of bridges, which are known without it. A pure function too. */
  def solids(cell: RegionCell): ArraySeq[RegionSolid] = ArraySeq.empty

  /** what of it moves or shines by the hour in one region that is drawn; null if nothing does */
  def life(app: ProstorApp, region: Region): SceneryLife | Null = null
}


object SceneryLayer {
  /** What most want; one who wants something else makes a list of one's own. */
  def usual(region: Region): ArraySeq[SceneryLayer] = ArraySeq(new GroundLayer(region), new HouseLayer, new GreenLayer(region), new TrafficLayer(region))

  /** of the usual ones, for the app */
  val types: ArraySeq[MaterialType[?]] = (Nature.types ++ GroundLayer.types ++ HouseLayer.types ++ TrafficLayer.types ++ GreenLayer.types).distinct
}
