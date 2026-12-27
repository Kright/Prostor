package me.kright.prostor.examples.street

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.model.{Model, Placement}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Where houses and trees stand.
 *
 * @param houses by [[HouseKind.all]] */
final case class Roadside(houses: ArraySeq[ArraySeq[Placement]], trees: ArraySeq[Placement]) {
  def ++(other: Roadside): Roadside = Roadside(houses.lazyZip(other.houses).map(_ ++ _), trees ++ other.trees)

  /** @param add is given a name, the places, what makes the model */
  def build(add: (String, FlatArray[Placement], Arena ?=> Model) => Unit): Unit = {
    for (((kind, places), i) <- HouseKind.all.zip(houses).zipWithIndex if places.nonEmpty) add(s"house $i", FlatArray.from(places), kind.model)
    add("tree", FlatArray.from(trees), StreetModels.tree(new Random(1)))
  }
}
