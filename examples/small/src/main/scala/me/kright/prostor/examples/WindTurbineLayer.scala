package me.kright.prostor.examples

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.importer.ModelSource
import me.kright.prostor.loading.{PartFile, PartModel, PartThing}
import me.kright.prostor.model.*
import me.kright.prostor.region.{AreaKind, GroundPoint, Region, RegionCell, RegionSolid}
import me.kright.prostor.scene.SceneNode
import me.kright.prostor.scenery.{CellDetail, SceneryLayer, SceneryLife, ShownCell}
import me.kright.prostor.view.Viewpoint

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** A layer of one's own: a wind turbine in each large field. It knows nothing of the other layers, nor they of it. */
final class WindTurbineLayer extends SceneryLayer {
  import WindTurbineLayer.*

  override def key: String = "wind turbines 1"

  override def things(cell: RegionCell, detail: CellDetail): ArraySeq[PartThing] = {
    val places = placesIn(cell)
    if (places.isEmpty) ArraySeq.empty
    else if (detail == CellDetail.Far) ArraySeq(PartModel(Placement.at(cell.square.middleX, 0, cell.square.middleZ)) {
      Model(Node("turbines", children = for (place <- places) yield Node("stand", standing(cell, place, cell.square.middleX, cell.square.middleZ), children = ArraySeq(turbine))))
    })
    else ArraySeq(PartFile(source, FlatArray.from(places.map(standing(cell, _, 0, 0)))))
  }

  override def solids(cell: RegionCell): ArraySeq[RegionSolid] = placesIn(cell).map(place => RegionSolid(place.at(cell.heights.land(place.x, place.z)), radius = 2.2, height = hub))

  override def life(app: ProstorApp, region: Region): SceneryLife = new WindTurbineLife(app)
}


object WindTurbineLayer {
  /** metres */
  val hub = 90.0
  private val source = ModelSource("wind-turbine", version = 1)(_ => Model(turbine))

  private def turbine(using Arena): Node = {
    val blade = MeshPart(SolidMesh.box("blade", -1, 2, -0.2, 1, 45, 0.2), Material("blade"))
    val blades = FlatArray.from(ArraySeq.tabulate(3)(i => Placement.at(0, 0, 0, bank = i * 2 * Math.PI / 3)))
    Node("turbine", parts = ArraySeq(MeshPart(SolidMesh.cone("mast", 2.2, 1.4, 0, hub, sides = 12), Material("mast"))), children = ArraySeq(new Node("rotor", rotor(0), ArraySeq(blade), copies = blades)))
  }

  def rotor(angle: Double): Placement = Placement.at(0, hub, 3, bank = angle)

  def placesIn(cell: RegionCell): ArraySeq[GroundPoint] =
    for (area <- cell.areas if area.kind == AreaKind.Farmland && area.wholeArea > 30_000 && cell.contains(area.shape.middle)) yield area.shape.middle

  private def standing(cell: RegionCell, place: GroundPoint, fromX: Double, fromZ: Double): Placement =
    Placement.at(place.x - fromX, cell.heights.land(place.x, place.z), place.z - fromZ)
}


final class WindTurbineLife(app: ProstorApp) extends SceneryLife {
  private val rotors = mutable.HashMap[ShownCell, ArraySeq[SceneNode]]()
  private var angle = 0.0

  def count: Int = rotors.valuesIterator.map(_.length).sum

  override def arrived(cell: ShownCell, nodes: ArraySeq[SceneNode]): Unit =
    if (cell.detail != CellDetail.Far) rotors(cell) = nodes.map(_.node("rotor"))

  override def left(cell: ShownCell): Unit = rotors -= cell

  override def follow(view: Viewpoint, dt: Double, hour: Double): Unit = {
    angle = (angle + 1.2 * dt) % (2 * Math.PI)
    for (nodes <- rotors.valuesIterator; node <- nodes) app.scene.move(node, WindTurbineLayer.rotor(angle))
  }
}
