package me.kright.prostor.examples.street

import me.kright.prostor.model.{LinearColor, Model}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** a house of the streets, four windows wide */
final case class HouseKind(floors: Int, wall: LinearColor) {
  def model(using Arena): Model = StreetModels.house(HouseKind.windows, floors, wall)
}


object HouseKind {
  val windows = 4

  val all: ArraySeq[HouseKind] = ArraySeq(
    HouseKind(2, LinearColor(0.75, 0.6, 0.38)),
    HouseKind(3, LinearColor(0.7, 0.68, 0.62)),
    HouseKind(4, LinearColor(0.62, 0.36, 0.26)),
    HouseKind(2, LinearColor(0.45, 0.55, 0.6)))
}
