package me.kright.prostor.scenery

import me.kright.prostor.loading.{PartModel, PartThing}
import me.kright.prostor.region.{DataHash, RegionCell}

import java.lang.foreign.Arena
import scala.util.Using

object LayerHash {
  /** of all that a layer makes of a cell */
  def of(layer: SceneryLayer, cell: RegionCell, detail: CellDetail): String = DataHash.hash(layer.things(cell, detail).map(of).mkString)

  def of(thing: PartThing): String = {
    val places = (0 until thing.places.size).map(thing.places(_)).mkString
    val model = thing match {
      case made: PartModel => Using.resource(Arena.ofShared().nn)(memory => DataHash.of(made.make(using memory).root))
      // which one it is `loading` keeps to itself
      case file => file.getClass.getMethod("model").nn.invoke(file).toString
    }
    s"$places $model"
  }
}
