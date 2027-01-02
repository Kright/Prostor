package me.kright.prostor.scenery.green

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.light.{Beam, Lamp, LampColor, PlacedLamp}
import me.kright.prostor.model.Placement
import me.kright.prostor.nature.{Plants, PlantsEye, Wind}
import me.kright.prostor.scene.{NodeLod, SceneModel, SceneNode}
import me.kright.prostor.scenery.{CellDetail, SceneryLife, ShownCell}
import me.kright.prostor.view.Viewpoint

import java.util.{Collections, WeakHashMap}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** What changes in a [[GreenLayer]]: the wind in its trees, and lamps by the hour. */
final class GreenLife(app: ProstorApp) extends SceneryLife {
  import GreenLife.*

  val wind: Wind = new Wind(app)
  private val eye = new PlantsEye(app)
  /** trees that have been told of the wind and the eye */
  private val blown = Collections.newSetFromMap(new WeakHashMap[SceneModel, java.lang.Boolean]).nn
  private val night = new ThingNight(app)
  private val lamps = ArrayBuffer.empty[PlacedLamp]

  override def arrived(cell: ShownCell, nodes: ArraySeq[SceneNode]): Unit = if (cell.detail != CellDetail.Far)
    for (node <- nodes if node.parts.nonEmpty) {
      val model = node.parts(0).model
      val name = model.model.root.name
      val things = thingsByName.getOrElse(name, null)
      if (trees(name)) {
        if (blown.add(model)) Plants.blow(app.scene, model, wind, eye)
      }
      else if (name == ContactShade.name) app.scene.lod(node, NodeLod(end = ContactShade.seenTo))
      else if (things != null) {
        night.materials.tell(model)
        if (!things.isLarge) app.scene.lod(node, NodeLod(end = smallTo))
        if (things.lampHeight > 0) {
          val head = app.scene.add(Placement.at(0, things.lampHeight, things.lampAhead, pitch = -Math.PI / 2), "light", node)
          val lamp = app.lights.add(if (things == StreetThing.StreetLamp) streetLight else lanternLight, head)
          lamp.factor = night.glow
          // afar nobody sees whose shadow it is
          lamp.castsShadow = cell.detail == CellDetail.Near
          lamps += lamp
        }
      }
    }

  override def follow(view: Viewpoint, dt: Double, hour: Double): Unit = {
    wind.follow()
    eye.follow(view)
    if (night.follow(hour)) {
      lamps.filterInPlace(!_.isClosed)
      lamps.foreach(_.factor = night.share)
    }
  }
}


private object GreenLife {
  private inline val smallTo = 220.0
  private val streetLight = Lamp(Beam.cone(candela = 480, inner = 0.6, outer = 1.05), LampColor.ofKelvin(3000), reach = 27)
  private val lanternLight = Lamp(Beam.cone(candela = 90, inner = 0.9, outer = 1.3), LampColor.ofKelvin(2600), reach = 17)
  private val thingsByName: Map[String, StreetThing] = StreetThing.values.map(thing => thing.toString -> thing).toMap
  private val trees: Set[String] = CityTree.values.map(_.kind.name).toSet
}
